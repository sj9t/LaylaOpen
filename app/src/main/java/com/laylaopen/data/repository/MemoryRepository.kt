package com.laylaopen.data.repository

import com.laylaopen.data.ai.EmbeddingEngine
import com.laylaopen.data.ai.LlamaEngine
import com.laylaopen.data.ai.PromptTurn
import com.laylaopen.data.local.MemoryDao
import com.laylaopen.data.local.MemoryEntity
import com.laylaopen.data.local.MessageEntity
import com.laylaopen.domain.model.GenerationParams
import com.laylaopen.domain.model.MessageRole
import com.laylaopen.domain.util.MemoryRanker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Long-term memory: periodically condenses recent chat into short notes, optionally embeds them
 * with an ONNX sentence model, and retrieves the most relevant notes for each new user message.
 */
class MemoryRepository(
    private val memoryDao: MemoryDao,
    private val embeddingEngine: EmbeddingEngine
) {

    fun observeMemories(characterId: Long): Flow<List<MemoryEntity>> =
        memoryDao.observeForCharacter(characterId)

    suspend fun getMemories(characterId: Long): List<MemoryEntity> =
        withContext(Dispatchers.IO) { memoryDao.getForCharacter(characterId) }

    suspend fun deleteMemory(id: Long) = withContext(Dispatchers.IO) { memoryDao.deleteById(id) }

    suspend fun clearMemories(characterId: Long) = withContext(Dispatchers.IO) {
        memoryDao.deleteForCharacter(characterId)
    }

    /**
     * Summarises the conversation chunk in [history] and stores the resulting memory note.
     * Returns the inserted memory, or null when nothing useful could be produced.
     */
    suspend fun summarizeAndStore(
        characterId: Long,
        sessionId: Long?,
        history: List<MessageEntity>,
        existingMemories: List<MemoryEntity>,
        engine: LlamaEngine,
        settings: AppSettings,
        maxTokens: Int = 220
    ): MemoryEntity? {
        if (history.isEmpty()) return null
        val transcript = history.joinToString("\n") { msg ->
            val speaker = if (msg.role == MessageRole.USER) "User" else "Character"
            val imageNote = if (msg.imagePath != null) " [shared an image]" else ""
            "$speaker$imageNote: ${msg.content.trim()}"
        }.takeLast(9000)
        if (transcript.isBlank()) return null

        val existingBlock = existingMemories.takeLast(10)
            .joinToString("\n") { "- ${it.summary.take(300)}" }
            .ifBlank { "(none yet)" }

        val system = "You keep concise long-term memory notes for a roleplay companion. " +
            "Record durable facts: the user's name, preferences, background, promises, key events, and the " +
            "current state of the relationship. Do not invent anything. Ignore small talk that has no lasting value."
        val user = buildString {
            appendLine("Existing memory notes:")
            appendLine(existingBlock)
            appendLine()
            appendLine("New conversation excerpt:")
            appendLine(transcript)
            appendLine()
            append("Write an updated memory note in under 140 words as short dash bullets. Only include facts worth remembering later.")
        }

        val raw = runCatching {
            engine.complete(
                messages = listOf(
                    PromptTurn(MessageRole.SYSTEM, system),
                    PromptTurn(MessageRole.USER, user)
                ),
                params = GenerationParams(
                    maxTokens = maxTokens,
                    temperature = 0.2f,
                    topP = 0.9f,
                    topK = 40,
                    minP = 0.05f,
                    repeatPenalty = 1.05f,
                    seed = -1
                )
            )
        }.getOrNull() ?: return null

        val summary = cleanupSummary(raw)
        if (summary.length < 8) return null

        val embedding = withContext(Dispatchers.Default) {
            runCatching {
                embeddingEngine.embed(summary, settings.embeddingModelPath, settings.embeddingVocabPath)
            }.getOrNull()?.let { MemoryRanker.packEmbedding(it) }
        }

        val entity = MemoryEntity(
            characterId = characterId,
            sessionId = sessionId,
            summary = summary,
            rawText = transcript.takeLast(2000),
            createdAt = System.currentTimeMillis(),
            coveredUpToTimestamp = history.lastOrNull()?.timestamp ?: System.currentTimeMillis(),
            embedding = embedding
        )
        val id = withContext(Dispatchers.IO) { memoryDao.insert(entity) }
        return entity.copy(id = id)
    }

    /**
     * Ranks stored memories against [query]. Uses embedding similarity when the memory and query
     * can be embedded; otherwise (or for memories without vectors) falls back to lexical overlap.
     */
    suspend fun retrieveRelevant(
        characterId: Long,
        query: String,
        settings: AppSettings,
        limit: Int = 5
    ): List<String> {
        if (query.isBlank()) return emptyList()
        val memories = getMemories(characterId)
        if (memories.isEmpty()) return emptyList()

        val queryEmbedding = withContext(Dispatchers.Default) {
            runCatching {
                embeddingEngine.embed(query, settings.embeddingModelPath, settings.embeddingVocabPath)
            }.getOrNull()
        }

        data class Scored(val summary: String, val score: Float)

        val scored = memories.map { memory ->
            val embedding = MemoryRanker.unpackEmbedding(memory.embedding)
            val semantic = if (queryEmbedding != null && embedding != null && embedding.size == queryEmbedding.size) {
                MemoryRanker.cosine(queryEmbedding, embedding)
            } else {
                null
            }
            val lexical = MemoryRanker.lexicalScore(query, memory.summary)
            val score = when {
                semantic != null -> semantic * 0.75f + lexical * 0.25f
                else -> lexical
            }
            Scored(memory.summary, score)
        }

        val threshold = if (queryEmbedding != null) 0.30f else 0.08f
        return scored
            .filter { it.score >= threshold }
            .sortedByDescending { it.score }
            .take(limit)
            .map { it.summary }
    }

    private fun cleanupSummary(raw: String): String {
        var text = raw
        text = text.replace(Regex("(?s).*?</think>"), "")
        text = text.replace(Regex("(?s)<\\|.*?\\|>"), "")
        text = text.trim()
        return text.take(1400)
    }
}

package com.laylaopen.domain.util

import com.laylaopen.domain.model.CharacterData
import com.laylaopen.domain.model.MessageRole
import com.laylaopen.domain.model.PromptMessage
import java.util.TimeZone

/**
 * Clean-room prompt assembly. Messages are produced in generic role/content form and are later
 * rendered through the GGUF model's own chat template inside llama.cpp.
 */
object PromptBuilder {

    const val DEFAULT_GLOBAL_SYSTEM_PROMPT =
        "Engage in an immersive, natural conversation. Stay in character, write vivid and " +
            "concise replies, and never speak or act on behalf of the user."

    data class Context(
        val card: CharacterData,
        val characterName: String,
        val userName: String,
        val userDescription: String,
        val globalSystemPrompt: String = DEFAULT_GLOBAL_SYSTEM_PROMPT,
        val characterNotes: String = "",
        val memories: List<String> = emptyList(),
        val nowMillis: Long = System.currentTimeMillis(),
        val timeZone: TimeZone = TimeZone.getDefault()
    )

    data class HistoryEntry(val role: String, val content: String)

    fun render(text: String, ctx: Context): String =
        Macros.render(text, ctx.characterName, ctx.userName, ctx.nowMillis, ctx.timeZone)

    /** Builds the system prompt from global instructions, card fields, persona, memories and time. */
    fun buildSystemPrompt(ctx: Context, extraInstructions: String? = null): String {
        val card = ctx.card
        val blocks = mutableListOf<String>()

        val global = ctx.globalSystemPrompt.trim()
        if (global.isNotEmpty()) {
            blocks += render(global, ctx)
        }

        val bio = buildString {
            appendLine("### Character")
            appendLine("Name: ${ctx.characterName}")
            card.description.takeIf { it.isNotBlank() }?.let { appendLine("Description: ${render(it, ctx)}") }
            card.personality.takeIf { it.isNotBlank() }?.let { appendLine("Personality: ${render(it, ctx)}") }
            card.scenario.takeIf { it.isNotBlank() }?.let { appendLine("Scenario: ${render(it, ctx)}") }
            if (ctx.characterNotes.isNotBlank()) {
                appendLine("Character instructions: ${render(ctx.characterNotes, ctx)}")
            }
            card.systemPrompt.takeIf { it.isNotBlank() }?.let {
                appendLine("Character system prompt: ${render(it, ctx)}")
            }
            card.mesExample.takeIf { it.isNotBlank() }?.let {
                appendLine("Example dialogue:")
                appendLine(render(it.trim(), ctx))
            }
        }.trim()
        blocks += bio

        val userBlock = buildString {
            appendLine("### User")
            append("The user's name is ${ctx.userName.ifBlank { "User" }}.")
            if (ctx.userDescription.isNotBlank()) {
                append(" About the user: ${render(ctx.userDescription, ctx)}")
            }
        }
        blocks += userBlock

        if (ctx.memories.isNotEmpty()) {
            blocks += buildString {
                appendLine("### Long-term memories")
                appendLine("These are things you remember from earlier conversations. Use them when relevant; do not repeat them mechanically.")
                ctx.memories.forEach { appendLine("- ${render(it, ctx)}") }
            }.trim()
        }

        val now = java.util.Date(ctx.nowMillis)
        val fmt = java.text.SimpleDateFormat("EEEE, MMMM d, yyyy 'at' HH:mm", java.util.Locale.getDefault())
        fmt.timeZone = ctx.timeZone
        blocks += "Current time: ${fmt.format(now)}"

        val extra = extraInstructions?.takeIf { it.isNotBlank() }
        if (extra != null) {
            blocks += render(extra, ctx)
        }

        return blocks.joinToString("\n\n").trim()
    }

    /**
     * Assembles the full message list: a single leading system message (which also folds in
     * the card's post-history instructions, keeping templates happy that reject later system
     * messages) followed by the user/assistant chat history.
     */
    fun buildMessages(
        ctx: Context,
        history: List<HistoryEntry>,
        postHistoryInstructions: String? = null
    ): List<PromptMessage> {
        val rendered = history
            .filter { it.content.isNotBlank() }
            .map { entry ->
                val role = when (entry.role) {
                    MessageRole.ASSISTANT -> MessageRole.ASSISTANT
                    MessageRole.SYSTEM -> MessageRole.SYSTEM
                    else -> MessageRole.USER
                }
                HistoryEntry(role, render(entry.content, ctx))
            }

        // A leading assistant message is the opening greeting. Fold it into the system prompt
        // so model chat templates always see a clean user/assistant alternation.
        var body = rendered
        var openingScene: String? = null
        if (body.firstOrNull()?.role == MessageRole.ASSISTANT) {
            openingScene = body.first().content.trim()
            body = body.drop(1)
        }

        // Merge consecutive messages with the same role (e.g. after edits or deletions) so
        // templates that enforce strict alternation never reject the prompt.
        val merged = mutableListOf<HistoryEntry>()
        for (entry in body) {
            if (entry.role == MessageRole.SYSTEM) continue
            val last = merged.lastOrNull()
            if (last != null && last.role == entry.role) {
                merged[merged.lastIndex] = HistoryEntry(last.role, last.content + "\n\n" + entry.content)
            } else {
                merged += entry
            }
        }

        val extras = buildList {
            val post = postHistoryInstructions?.takeIf { it.isNotBlank() } ?: ctx.card.postHistoryInstructions
            if (post.isNotBlank()) add("### Final instructions\n${post.trim()}")
            if (!openingScene.isNullOrBlank()) add("### Opening message (already shown to the user)\n$openingScene")
        }.joinToString("\n\n")

        val messages = mutableListOf<PromptMessage>()
        messages += PromptMessage(MessageRole.SYSTEM, buildSystemPrompt(ctx, extras.ifBlank { null }))
        merged.forEach { entry -> messages += PromptMessage(entry.role, entry.content) }
        return messages
    }

    /** Drops the oldest non-system history entries until [fits] reports true. */
    fun trimHistory(
        systemPrefix: List<HistoryEntry>,
        history: List<HistoryEntry>,
        minKeep: Int = 1,
        fits: (List<HistoryEntry>) -> Boolean
    ): List<HistoryEntry> {
        var current = history
        while (current.size > minKeep && !fits(systemPrefix + current)) {
            current = current.drop(1)
        }
        return current
    }
}

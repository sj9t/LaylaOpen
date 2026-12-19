package com.laylaopen.data.repository

import android.content.Context
import androidx.room.withTransaction
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import com.laylaopen.data.local.AppDatabase
import com.laylaopen.data.local.CharacterDao
import com.laylaopen.data.local.CharacterEntity
import com.laylaopen.data.local.MemoryDao
import com.laylaopen.data.local.MessageDao
import com.laylaopen.data.local.MessageEntity
import com.laylaopen.data.local.PersonaDao
import com.laylaopen.data.local.PersonaEntity
import com.laylaopen.data.local.SessionDao
import com.laylaopen.data.local.SessionEntity
import com.laylaopen.domain.model.CharacterCardV2
import com.laylaopen.domain.model.CharacterData
import com.laylaopen.domain.model.MessageRole
import com.laylaopen.domain.util.CharacterCardCodec
import com.laylaopen.domain.util.Macros
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

data class ImportOutcome(val id: Long? = null, val error: String? = null)

class CharacterRepository(
    private val context: Context,
    private val database: AppDatabase,
    private val characterDao: CharacterDao,
    private val sessionDao: SessionDao,
    private val messageDao: MessageDao,
    private val memoryDao: MemoryDao,
    private val personaDao: PersonaDao,
    private val imageStore: ImageStore
) {

    fun observeCharacters(): Flow<List<CharacterEntity>> = characterDao.observeAll()

    suspend fun getCharacter(id: Long): CharacterEntity? = characterDao.getById(id)

    fun parseCard(entity: CharacterEntity): CharacterCardV2 =
        runCatching { CharacterCardCodec.decodeJsonString(entity.cardJson) }
            .getOrElse { CharacterCardV2(data = CharacterData(name = entity.name)) }

    suspend fun seedIfNeeded() = withContext(Dispatchers.IO) {
        if (characterDao.count() == 0) {
            BuiltInCharacters.all().forEach { card ->
                val json = CharacterCardCodec.encode(card)
                characterDao.insert(
                    CharacterEntity(
                        cardJson = json,
                        name = card.data.name,
                        avatarPath = null,
                        builtIn = true,
                        voiceEnabled = true,
                        imageGenEnabled = card.data.name == "Elowen Thistlewood"
                    )
                )
            }
        }
        ensureDefaultPersona()
    }

    suspend fun ensureDefaultPersona(): PersonaEntity = withContext(Dispatchers.IO) {
        personaDao.getDefault() ?: run {
            val id = personaDao.insert(PersonaEntity(name = "User", description = "", isDefault = true))
            personaDao.getById(id) ?: PersonaEntity(id = id, name = "User", isDefault = true)
        }
    }

    suspend fun saveCharacter(
        id: Long?,
        card: CharacterCardV2,
        avatarPath: String?,
        voiceEnabled: Boolean,
        imageGenEnabled: Boolean,
        imagePromptPrefix: String
    ): Long = withContext(Dispatchers.IO) {
        val normalized = card.copy(
            spec = "chara_card_v2",
            specVersion = "2.0",
            data = card.data.copy(name = card.data.name.trim().ifBlank { "Unnamed" })
        )
        val json = CharacterCardCodec.encode(normalized)
        if (id == null || id <= 0L) {
            characterDao.insert(
                CharacterEntity(
                    cardJson = json,
                    name = normalized.data.name,
                    avatarPath = avatarPath,
                    voiceEnabled = voiceEnabled,
                    imageGenEnabled = imageGenEnabled,
                    imagePromptPrefix = imagePromptPrefix,
                    builtIn = false
                )
            )
        } else {
            val existing = characterDao.getById(id) ?: throw IllegalArgumentException("Character not found")
            characterDao.update(
                existing.copy(
                    cardJson = json,
                    name = normalized.data.name,
                    avatarPath = avatarPath,
                    updatedAt = System.currentTimeMillis(),
                    voiceEnabled = voiceEnabled,
                    imageGenEnabled = imageGenEnabled,
                    imagePromptPrefix = imagePromptPrefix
                )
            )
            id
        }
    }

    /** Deletes a character together with its sessions, messages and memories in one transaction. */
    suspend fun deleteCharacter(id: Long) = withContext(Dispatchers.IO) {
        database.withTransaction {
            val character = characterDao.getById(id) ?: return@withTransaction
            sessionDao.idsForCharacter(id).forEach { sessionId ->
                messageDao.deleteForSession(sessionId)
            }
            sessionDao.deleteForCharacter(id)
            memoryDao.deleteForCharacter(id)
            characterDao.delete(character)
        }
    }

    suspend fun importAvatarFromUri(uri: Uri): String? = imageStore.importAvatar(uri, 512)

    /** Imports a Tavern V2 JSON or PNG character card picked through the storage picker. */
    suspend fun importCardFromUri(uri: Uri): ImportOutcome = withContext(Dispatchers.IO) {
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext ImportOutcome(error = "Unable to read the selected file")
            if (bytes.isEmpty()) return@withContext ImportOutcome(error = "The selected file is empty")
            val card: CharacterCardV2
            var avatarPath: String? = null
            if (CharacterCardCodec.isPng(bytes)) {
                card = CharacterCardCodec.readFromPng(bytes)
                    ?: return@withContext ImportOutcome(error = "This PNG does not contain a character card")
                avatarPath = imageStore.saveAvatarBytes(bytes)
            } else {
                card = runCatching { CharacterCardCodec.decodeJsonBytes(bytes) }
                    .getOrElse { return@withContext ImportOutcome(error = "Invalid character card: ${it.message}") }
            }
            val id = saveCharacter(
                id = null,
                card = card,
                avatarPath = avatarPath,
                voiceEnabled = true,
                imageGenEnabled = false,
                imagePromptPrefix = ""
            )
            ImportOutcome(id = id)
        } catch (t: Throwable) {
            ImportOutcome(error = t.message ?: "Import failed")
        }
    }

    suspend fun exportCardJson(character: CharacterEntity): ByteArray =
        exportCardJson(parseCard(character))

    suspend fun exportCardJson(card: CharacterCardV2): ByteArray = withContext(Dispatchers.IO) {
        CharacterCardCodec.encode(card).toByteArray(Charsets.UTF_8)
    }

    /** Builds a PNG card: uses the character's avatar when present, else a generated cover. */
    suspend fun exportCardPng(character: CharacterEntity): ByteArray = withContext(Dispatchers.IO) {
        exportCardPng(parseCard(character), character.avatarPath)
    }

    suspend fun exportCardPng(card: CharacterCardV2, avatarPath: String?): ByteArray = withContext(Dispatchers.IO) {
        val avatarBytes = avatarPath?.let { path ->
            runCatching { File(path).takeIf { it.isFile }?.readBytes() }.getOrNull()
        }
        val pngBytes = avatarBytes?.takeIf { CharacterCardCodec.isPng(it) } ?: run {
            val bitmap = avatarBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                ?: renderPlaceholderCover(card.data.name)
            ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        }
        CharacterCardCodec.embedIntoPng(pngBytes, card)
    }

    private fun renderPlaceholderCover(name: String): Bitmap {
        val size = 512
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, size.toFloat(), size.toFloat(),
            intArrayOf(Color.parseColor("#241B4D"), Color.parseColor("#6C5CE7"), Color.parseColor("#B8AEFF")),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        paint.shader = null
        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 220f
        val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        val y = size / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(initial, size / 2f, y, paint)
        return bitmap
    }

    // ---- Sessions & greetings ----

    suspend fun ensureSession(character: CharacterEntity, personaName: String): Long = withContext(Dispatchers.IO) {
        val existing = sessionDao.latestForCharacter(character.id)
        if (existing != null) return@withContext existing.id
        createSession(character, personaName)
    }

    suspend fun createSession(character: CharacterEntity, personaName: String): Long = withContext(Dispatchers.IO) {
        val sessionId = sessionDao.insert(SessionEntity(characterId = character.id, title = character.name))
        val card = parseCard(character)
        val greeting = card.data.firstMes.takeIf { it.isNotBlank() }?.let { first ->
            Macros.render(first.trim(), card.data.name, personaName)
        }
        if (!greeting.isNullOrBlank()) {
            messageDao.insert(
                MessageEntity(
                    sessionId = sessionId,
                    role = MessageRole.ASSISTANT,
                    content = greeting,
                    isGreeting = true
                )
            )
        }
        sessionId
    }

    suspend fun touchSession(sessionId: Long) = withContext(Dispatchers.IO) {
        val session = sessionDao.getById(sessionId) ?: return@withContext
        sessionDao.update(session.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteSession(sessionId: Long) = withContext(Dispatchers.IO) {
        sessionDao.deleteById(sessionId)
    }
}

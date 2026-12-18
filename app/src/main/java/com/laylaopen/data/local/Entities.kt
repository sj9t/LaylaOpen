package com.laylaopen.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "characters")
data class CharacterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cardJson: String,
    val name: String,
    val avatarPath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val builtIn: Boolean = false,
    val voiceEnabled: Boolean = true,
    val imageGenEnabled: Boolean = false,
    val imagePromptPrefix: String = ""
)

@Entity(
    tableName = "sessions",
    foreignKeys = [
        ForeignKey(
            entity = CharacterEntity::class,
            parentColumns = ["id"],
            childColumns = ["characterId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("characterId")]
)
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val characterId: Long,
    val title: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val greetingIndex: Int = 0
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val role: String,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val imagePath: String? = null,
    val audioPath: String? = null,
    val isGreeting: Boolean = false
)

@Entity(tableName = "personas")
data class PersonaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val avatarPath: String? = null,
    val isDefault: Boolean = false
)

@Entity(
    tableName = "memories",
    indices = [Index("characterId")]
)
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val characterId: Long,
    val sessionId: Long? = null,
    val summary: String,
    val rawText: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val coveredUpToTimestamp: Long = 0,
    val embedding: ByteArray? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MemoryEntity) return false
        return id == other.id && characterId == other.characterId && sessionId == other.sessionId &&
            summary == other.summary && rawText == other.rawText && createdAt == other.createdAt &&
            coveredUpToTimestamp == other.coveredUpToTimestamp && embedding.contentEquals(other.embedding)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + characterId.hashCode()
        result = 31 * result + (sessionId?.hashCode() ?: 0)
        result = 31 * result + summary.hashCode()
        result = 31 * result + rawText.hashCode()
        result = 31 * result + createdAt.hashCode()
        result = 31 * result + coveredUpToTimestamp.hashCode()
        result = 31 * result + (embedding?.contentHashCode() ?: 0)
        return result
    }
}

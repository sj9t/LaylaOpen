package com.laylaopen.domain.model

/** A single message in the model's chat template. */
data class PromptMessage(val role: String, val content: String)

data class GenerationParams(
    val maxTokens: Int = 320,
    val temperature: Float = 0.8f,
    val topP: Float = 0.95f,
    val topK: Int = 40,
    val minP: Float = 0.05f,
    val repeatPenalty: Float = 1.1f,
    val seed: Int = -1
)

data class Persona(
    val id: Long = 0,
    val name: String = "User",
    val description: String = "",
    val avatarPath: String? = null,
    val isDefault: Boolean = false
)

object MessageRole {
    const val USER = "user"
    const val ASSISTANT = "assistant"
    const val SYSTEM = "system"
}

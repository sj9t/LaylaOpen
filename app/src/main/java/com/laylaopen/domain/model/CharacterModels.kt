package com.laylaopen.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * TavernAI / SillyTavern "chara_card_v2" character card (spec 2.0).
 * Kept intentionally lenient: unknown fields are ignored and missing fields fall back to defaults.
 */
@Serializable
data class CharacterCardV2(
    val spec: String = "chara_card_v2",
    @SerialName("spec_version") val specVersion: String = "2.0",
    val data: CharacterData = CharacterData()
)

@Serializable
data class CharacterData(
    val name: String = "",
    val description: String = "",
    val personality: String = "",
    val scenario: String = "",
    @SerialName("first_mes") val firstMes: String = "",
    @SerialName("mes_example") val mesExample: String = "",
    @SerialName("creator_notes") val creatorNotes: String = "",
    @SerialName("system_prompt") val systemPrompt: String = "",
    @SerialName("post_history_instructions") val postHistoryInstructions: String = "",
    @SerialName("alternate_greetings") val alternateGreetings: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val creator: String = "",
    @SerialName("character_version") val characterVersion: String = "",
    val extensions: JsonObject? = null
)

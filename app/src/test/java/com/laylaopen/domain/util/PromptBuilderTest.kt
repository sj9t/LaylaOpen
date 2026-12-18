package com.laylaopen.domain.util

import com.laylaopen.domain.model.CharacterData
import com.laylaopen.domain.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class PromptBuilderTest {

    private val ctx = PromptBuilder.Context(
        card = CharacterData(
            name = "Mira",
            description = "Librarian of {{char}}'s tower.",
            personality = "Warm.",
            scenario = "Stormy night.",
            firstMes = "Welcome, {{user}}!",
            postHistoryInstructions = "Never write for {{user}}."
        ),
        characterName = "Mira",
        userName = "Alex",
        userDescription = "A traveler.",
        globalSystemPrompt = "Be immersive.",
        memories = listOf("Alex loves tea."),
        nowMillis = 1_700_000_000_000L,
        timeZone = TimeZone.getTimeZone("UTC")
    )

    @Test
    fun systemPromptIncludesCharacterPersonaMemoriesAndTime() {
        val prompt = PromptBuilder.buildSystemPrompt(ctx)
        assertTrue(prompt.contains("Be immersive."))
        assertTrue(prompt.contains("Name: Mira"))
        assertTrue(prompt.contains("Librarian of Mira's tower."))
        assertTrue(prompt.contains("The user's name is Alex."))
        assertTrue(prompt.contains("Alex loves tea."))
        assertTrue(prompt.contains("2023"))
    }

    @Test
    fun greetingIsFoldedIntoSystemPrompt() {
        val messages = PromptBuilder.buildMessages(
            ctx,
            listOf(
                PromptBuilder.HistoryEntry(MessageRole.ASSISTANT, "Welcome, {{user}}!"),
                PromptBuilder.HistoryEntry(MessageRole.USER, "Thanks, {{char}}."),
                PromptBuilder.HistoryEntry(MessageRole.ASSISTANT, "Tea?")
            )
        )
        assertEquals(3, messages.size)
        assertEquals(MessageRole.SYSTEM, messages[0].role)
        assertTrue(messages[0].content.contains("Welcome, Alex!"))
        assertTrue(messages[0].content.contains("Never write for Alex."))
        assertEquals(MessageRole.USER, messages[1].role)
        assertEquals("Thanks, Mira.", messages[1].content)
        assertEquals(MessageRole.ASSISTANT, messages[2].role)
        assertEquals("Tea?", messages[2].content)
    }

    @Test
    fun consecutiveSameRoleMessagesAreMerged() {
        val messages = PromptBuilder.buildMessages(
            ctx,
            listOf(
                PromptBuilder.HistoryEntry(MessageRole.USER, "One"),
                PromptBuilder.HistoryEntry(MessageRole.USER, "Two"),
                PromptBuilder.HistoryEntry(MessageRole.ASSISTANT, "Reply")
            )
        )
        assertEquals(3, messages.size)
        assertEquals("One\n\nTwo", messages[1].content)
        assertEquals("Reply", messages[2].content)
    }

    @Test
    fun blankMessagesAreDropped() {
        val messages = PromptBuilder.buildMessages(
            ctx,
            listOf(
                PromptBuilder.HistoryEntry(MessageRole.USER, "   "),
                PromptBuilder.HistoryEntry(MessageRole.USER, "Hello")
            )
        )
        assertEquals(2, messages.size)
        assertEquals("Hello", messages[1].content)
    }

    @Test
    fun trimHistoryDropsOldestUntilFits() {
        val history = (1..5).map { PromptBuilder.HistoryEntry(MessageRole.USER, "msg$it") }
        val kept = PromptBuilder.trimHistory(emptyList(), history, minKeep = 2) { it.size <= 3 }
        assertEquals(3, kept.size)
        assertEquals("msg3", kept.first().content)
    }

    @Test
    fun customGlobalPromptCanBeEmpty() {
        val empty = PromptBuilder.buildSystemPrompt(ctx.copy(globalSystemPrompt = ""))
        assertFalse(empty.contains("Be immersive."))
    }
}

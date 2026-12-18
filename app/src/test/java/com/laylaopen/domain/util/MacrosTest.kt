package com.laylaopen.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class MacrosTest {

    private val utc = TimeZone.getTimeZone("UTC")

    @Test
    fun replacesCharacterAndUser() {
        val out = Macros.render("{{char}} greets {{user}}.", "Mira", "Alex")
        assertEquals("Mira greets Alex.", out)
    }

    @Test
    fun blankNamesFallBackToDefaults() {
        assertEquals("Assistant meets User", Macros.render("{{char}} meets {{user}}", "  ", ""))
    }

    @Test
    fun replacesDateAndTime() {
        val millis = 1_700_000_000_000L // 2023-11-14 22:13:20 UTC
        val out = Macros.render("{{date}} {{time}} {{weekday}}", "A", "B", millis, utc)
        assertTrue(out.contains("2023-11-14"))
        assertTrue(out.contains("22:13"))
        assertTrue(out.contains("Tuesday"))
    }

    @Test
    fun resolvesRandomChoicesAndRemovesComments() {
        val out = Macros.render("{{random:red,green,blue}} {{// hidden note}}", "A", "B")
        assertTrue(out.trim() in listOf("red", "green", "blue"))
        assertFalse(out.contains("hidden note"))
    }

    @Test
    fun newlineAndTrim() {
        assertEquals("a\nb", Macros.render("a{{newline}}b{{trim}}", "A", "B"))
    }

    @Test
    fun leavesUnknownMacrosUntouched() {
        assertEquals("{{unknown}}", Macros.render("{{unknown}}", "A", "B"))
    }
}

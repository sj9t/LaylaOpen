package com.laylaopen.domain.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * Substitutes the common character-card macros used by SillyTavern-style cards:
 * {{char}}, {{user}}, {{time}}, {{date}}, {{newline}}, {{random:a,b,c}}, {{uuid}}.
 */
object Macros {

    private val randomPattern = Regex("\\{\\{random:(.*?)}}", RegexOption.DOT_MATCHES_ALL)

    fun render(
        text: String,
        charName: String,
        userName: String,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        if (text.isEmpty()) return text
        var out = text
        out = out.replace("{{char}}", charName.ifBlank { "Assistant" })
        out = out.replace("{{user}}", userName.ifBlank { "User" })
        out = out.replace("{{newline}}", "\n")
        out = out.replace("{{trim}}", "")
        out = out.replace("{{time}}", format(nowMillis, timeZone, "HH:mm"))
        out = out.replace("{{date}}", format(nowMillis, timeZone, "yyyy-MM-dd"))
        out = out.replace("{{weekday}}", format(nowMillis, timeZone, "EEEE"))
        out = randomPattern.replace(out) { match ->
            val options = match.groupValues[1].split(",", "::")
            if (options.isEmpty()) "" else options.random().trim()
        }
        out = out.replace("{{uuid}}", UUID.randomUUID().toString())
        out = Regex("\\{\\{//.*?}}", RegexOption.DOT_MATCHES_ALL).replace(out, "")
        return out
    }

    private fun format(millis: Long, tz: TimeZone, pattern: String): String {
        val fmt = SimpleDateFormat(pattern, Locale.getDefault())
        fmt.timeZone = tz
        return fmt.format(Date(millis))
    }
}

package com.tanos.inami.common

import java.time.LocalDate
import java.time.Month
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * Comment dates arrive in whatever shape each provider uses ("2026-08-08T10:00Z", "2026 8 august", "Aug 8, 2026").
 * Shows them all as day, month, year ("8 August 2026"); relative or unrecognised text is returned unchanged.
 */
object CommentDates {
    fun display(raw: String, locale: Locale = Locale.getDefault()): String {
        val text = raw.trim()
        if (text.isEmpty()) return text
        val date = parse(text) ?: return text
        return DateTimeFormatter.ofPattern("d MMMM yyyy", locale).format(date)
    }

    internal fun parse(text: String): LocalDate? {
        runCatching { return OffsetDateTime.parse(text).toLocalDate() }
        ISO_DATE.find(text)?.let { match ->
            val (year, month, day) = match.destructured
            return safeDate(year.toInt(), month.toInt(), day.toInt())
        }
        YEAR_DAY_MONTH.matchEntire(text)?.let { match ->
            val (year, day, month) = match.destructured
            return monthOf(month)?.let { safeDate(year.toInt(), it, day.toInt()) }
        }
        YEAR_MONTH_DAY.matchEntire(text)?.let { match ->
            val (year, month, day) = match.destructured
            return monthOf(month)?.let { safeDate(year.toInt(), it, day.toInt()) }
        }
        MONTH_DAY_YEAR.matchEntire(text)?.let { match ->
            val (month, day, year) = match.destructured
            return monthOf(month)?.let { safeDate(year.toInt(), it, day.toInt()) }
        }
        DAY_MONTH_YEAR.matchEntire(text)?.let { match ->
            val (day, month, year) = match.destructured
            return monthOf(month)?.let { safeDate(year.toInt(), it, day.toInt()) }
        }
        return null
    }

    private fun monthOf(name: String): Int? {
        val key = name.trim('.', ',').lowercase(Locale.ROOT)
        if (key.length < 3) return null
        return Month.entries.firstOrNull { month ->
            val full = month.getDisplayName(TextStyle.FULL, Locale.ENGLISH).lowercase(Locale.ROOT)
            full == key || full.startsWith(key)
        }?.value
    }

    private fun safeDate(year: Int, month: Int, day: Int): LocalDate? = runCatching { LocalDate.of(year, month, day) }.getOrNull()

    private val ISO_DATE = Regex("""^(\d{4})-(\d{2})-(\d{2})""")
    private val YEAR_DAY_MONTH = Regex("""(\d{4})[\s,./-]+(\d{1,2})[\s,./-]+([A-Za-z]{3,}\.?)""")
    private val YEAR_MONTH_DAY = Regex("""(\d{4})[\s,./-]+([A-Za-z]{3,}\.?)[\s,./-]+(\d{1,2})""")
    private val MONTH_DAY_YEAR = Regex("""([A-Za-z]{3,}\.?)\s+(\d{1,2})(?:st|nd|rd|th)?,?\s+(\d{4})""")
    private val DAY_MONTH_YEAR = Regex("""(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?([A-Za-z]{3,}\.?),?\s+(\d{4})""")
}

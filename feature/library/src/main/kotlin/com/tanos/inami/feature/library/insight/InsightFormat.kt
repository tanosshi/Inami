package com.tanos.inami.feature.library.insight

import com.tanos.inami.model.InsightRange
import com.tanos.inami.model.ListeningInsight
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** One hero bar: a day, a month or a year depending on the range. Future slots draw as an empty track. */
internal data class InsightBar(val listenedMs: Long, val label: String, val description: String, val future: Boolean)

internal enum class TrendDirection { UP, DOWN, FLAT, NONE }

/** The hero sentence under the total: how much more or less than the same stretch of the previous period. */
internal data class InsightComparison(val text: String, val direction: TrendDirection)

/** A quarter of the day for the hero strip; [share] of the range's listening, 0 when nothing was played. */
internal data class DayPart(val label: String, val hours: IntRange, val listenedMs: Long, val share: Float)

internal object InsightFormat {
    private val locale: Locale get() = Locale.getDefault()

    fun count(value: Int): String = NumberFormat.getIntegerInstance(locale).format(value)

    fun percent(fraction: Float): String = "${(fraction * 100f).roundToInt()}%"

    /** "3 h 12 min", "38 min" or "under a minute". */
    fun duration(ms: Long): String {
        val minutes = ms / 60_000L
        if (minutes < 1L) return if (ms > 0L) "under a minute" else "0 min"
        val hours = minutes / 60L
        val rest = minutes % 60L
        return when {
            hours == 0L -> "$rest min"
            rest == 0L -> "${count(hours.toInt())} h"
            else -> "${count(hours.toInt())} h $rest min"
        }
    }

    /** Number and unit pairs for the hero, so units can be set smaller than the figures. */
    fun durationParts(ms: Long): List<Pair<String, String>> {
        val minutes = ms / 60_000L
        val hours = minutes / 60L
        val rest = minutes % 60L
        return when {
            hours == 0L -> listOf(rest.toString() to "min")
            hours >= 100L || rest == 0L -> listOf(count(hours.toInt()) to "h")
            else -> listOf(count(hours.toInt()) to "h", rest.toString() to "min")
        }
    }

    fun hour(hour: Int): String =
        LocalTime.of(hour.coerceIn(0, 23), 0).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))

    fun weekday(day: DayOfWeek, style: TextStyle = TextStyle.FULL): String = day.getDisplayName(style, locale)

    fun date(day: LocalDate): String = day.format(DateTimeFormatter.ofPattern("EEE d MMM", locale))

    /** "2 h 10 min more than last week by now"; all time reads as the first play instead. */
    fun comparison(insight: ListeningInsight): InsightComparison {
        val previousLabel = insight.range.previous
        if (insight.range == InsightRange.ALL_TIME) {
            val first = insight.firstPlayDay ?: return InsightComparison("Nothing played yet", TrendDirection.NONE)
            val since = first.format(DateTimeFormatter.ofPattern("d MMM yyyy", locale))
            return InsightComparison("Since $since · ${count(insight.activeDays)} days with music", TrendDirection.NONE)
        }
        val before = insight.previous?.listenedMs ?: return InsightComparison("Nothing to compare with yet", TrendDirection.NONE)
        val now = insight.totals.listenedMs
        val diff = now - before
        val sameStretch = " by now"
        return when {
            before <= 0L && now <= 0L -> InsightComparison("Quiet, like $previousLabel", TrendDirection.FLAT)
            before <= 0L -> InsightComparison("Nothing played $previousLabel$sameStretch", TrendDirection.UP)
            abs(diff) < 60_000L || abs(diff).toFloat() / before < 0.01f -> InsightComparison("About the same as $previousLabel", TrendDirection.FLAT)
            diff > 0L -> InsightComparison("${duration(diff)} more than $previousLabel$sameStretch", TrendDirection.UP)
            else -> InsightComparison("${duration(-diff)} less than $previousLabel$sameStretch", TrendDirection.DOWN)
        }
    }

    fun dayParts(insight: ListeningInsight): List<DayPart> {
        val total = insight.hourMs.sum()
        return listOf(
            "Night" to 0..5,
            "Morning" to 6..11,
            "Afternoon" to 12..17,
            "Evening" to 18..23,
        ).map { (label, hours) ->
            val ms = hours.sumOf { insight.hourMs.getOrElse(it) { 0L } }
            DayPart(label, hours, ms, if (total > 0L) ms.toFloat() / total else 0f)
        }
    }

    fun span(insight: ListeningInsight): String {
        val window = insight.window
        val first = window.firstDay ?: insight.firstPlayDay
        val today = window.today
        return when {
            first == null -> "Nothing played yet"
            insight.range == InsightRange.ALL_TIME -> "Since ${first.format(DateTimeFormatter.ofPattern("d MMM yyyy", locale))}"
            insight.range == InsightRange.YEAR -> "${first.year} so far"
            insight.range == InsightRange.MONTH -> first.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
            first == today -> date(today)
            else -> "${first.format(DateTimeFormatter.ofPattern("d MMM", locale))} – ${today.format(DateTimeFormatter.ofPattern("d MMM", locale))}"
        }
    }

    fun bars(insight: ListeningInsight): List<InsightBar> {
        val byDay = insight.days.associate { it.date to it.listenedMs }
        val today = insight.window.today
        return when (insight.range) {
            InsightRange.WEEK -> {
                val first = insight.window.firstDay ?: today
                (0L until 7L).map { offset ->
                    val day = first.plusDays(offset)
                    InsightBar(byDay[day] ?: 0L, weekday(day.dayOfWeek, TextStyle.NARROW), date(day), day.isAfter(today))
                }
            }
            InsightRange.MONTH -> {
                val month = YearMonth.from(today)
                (1..month.lengthOfMonth()).map { dayOfMonth ->
                    val day = month.atDay(dayOfMonth)
                    val label = if (dayOfMonth == 1 || dayOfMonth % 7 == 1) dayOfMonth.toString() else ""
                    InsightBar(byDay[day] ?: 0L, label, date(day), day.isAfter(today))
                }
            }
            InsightRange.YEAR -> {
                val totals = LongArray(12)
                insight.days.forEach { if (it.date.year == today.year) totals[it.date.monthValue - 1] += it.listenedMs }
                (1..12).map { month ->
                    val ym = YearMonth.of(today.year, month)
                    InsightBar(
                        totals[month - 1],
                        ym.month.getDisplayName(TextStyle.NARROW, locale),
                        ym.format(DateTimeFormatter.ofPattern("MMMM", locale)),
                        month > today.monthValue,
                    )
                }
            }
            InsightRange.ALL_TIME -> allTimeBars(insight, today)
        }
    }

    /** Years once there are two or more, otherwise the months since the first play (at least six, so one month is not a single slab). */
    private fun allTimeBars(insight: ListeningInsight, today: LocalDate): List<InsightBar> {
        val first = insight.firstPlayDay ?: insight.days.firstOrNull()?.date ?: return emptyList()
        if (today.year - first.year >= 1) {
            val totals = HashMap<Int, Long>()
            insight.days.forEach { totals[it.date.year] = (totals[it.date.year] ?: 0L) + it.listenedMs }
            val firstYear = maxOf(first.year, today.year - MAX_YEARS + 1)
            return (firstYear..today.year).map { year ->
                InsightBar(totals[year] ?: 0L, "’${(year % 100).toString().padStart(2, '0')}", year.toString(), false)
            }
        }
        val totals = HashMap<YearMonth, Long>()
        insight.days.forEach { YearMonth.from(it.date).let { ym -> totals[ym] = (totals[ym] ?: 0L) + it.listenedMs } }
        val end = YearMonth.from(today)
        val start = minOf(YearMonth.from(first), end.minusMonths(5))
        return generateSequence(start) { it.plusMonths(1) }.takeWhile { !it.isAfter(end) }.map { ym ->
            InsightBar(
                totals[ym] ?: 0L,
                ym.month.getDisplayName(TextStyle.NARROW, locale),
                ym.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale)),
                false,
            )
        }.toList()
    }

    private const val MAX_YEARS = 12
}

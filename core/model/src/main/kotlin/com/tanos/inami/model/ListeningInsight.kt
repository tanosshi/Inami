package com.tanos.inami.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Calendar ranges, each starting at local midnight so "this week" means the same thing at 00:05 and 23:55. */
enum class InsightRange(val label: String, val current: String, val previous: String) {
    WEEK("Week", "This week", "last week"),
    MONTH("Month", "This month", "last month"),
    YEAR("Year", "This year", "last year"),
    ALL_TIME("All time", "All time", ""),
}

/**
 * [startSec] inclusive, [endSec] exclusive. The previous window covers the same elapsed time in the period
 * before, so Wednesday evening compares with last Monday-to-Wednesday-evening, not with a whole finished week.
 */
data class InsightWindow(
    val startSec: Long,
    val endSec: Long,
    val previousStartSec: Long?,
    val previousEndSec: Long?,
    val firstDay: LocalDate?,
    val today: LocalDate,
)

fun InsightRange.window(now: Instant, zone: ZoneId, firstDayOfWeek: DayOfWeek): InsightWindow {
    val today = now.atZone(zone).toLocalDate()
    val endSec = now.epochSecond + 1
    val firstDay = when (this) {
        InsightRange.WEEK -> today.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
        InsightRange.MONTH -> today.withDayOfMonth(1)
        InsightRange.YEAR -> today.withDayOfYear(1)
        InsightRange.ALL_TIME -> return InsightWindow(0L, endSec, null, null, null, today)
    }
    val previousFirstDay = when (this) {
        InsightRange.WEEK -> firstDay.minusWeeks(1)
        InsightRange.MONTH -> firstDay.minusMonths(1)
        else -> firstDay.minusYears(1)
    }
    val startSec = firstDay.atStartOfDay(zone).toEpochSecond()
    val previousStartSec = previousFirstDay.atStartOfDay(zone).toEpochSecond()
    return InsightWindow(
        startSec = startSec,
        endSec = endSec,
        previousStartSec = previousStartSec,
        previousEndSec = minOf(previousStartSec + (endSec - startSec), startSec),
        firstDay = firstDay,
        today = today,
    )
}

/** Plays shorter than this that did not finish are accidental taps and never count as a listen. */
const val INSIGHT_NOISE_FLOOR_MS = 5_000L

/** A gap longer than this between one listen ending and the next starting begins a new session. */
const val INSIGHT_SESSION_GAP_SEC = 30L * 60L

data class InsightTotals(
    val listenedMs: Long,
    val plays: Int,
    val starts: Int,
    val songs: Int,
    val artists: Int,
) {
    /** Share of started songs that played to the end; null until something was started. */
    val completionRate: Float? get() = if (starts > 0) plays.coerceAtMost(starts).toFloat() / starts else null

    companion object {
        val Empty = InsightTotals(0L, 0, 0, 0, 0)
    }
}

data class InsightDay(val date: LocalDate, val listenedMs: Long, val plays: Int)

data class InsightSong(
    val key: String,
    val libraryId: Long?,
    val title: String,
    val artist: String,
    val album: String?,
    val artworkUri: String?,
    val plays: Int,
    val listenedMs: Long,
)

data class InsightArtist(
    val name: String,
    val artistId: Long?,
    val imageUri: String?,
    val plays: Int,
    val listenedMs: Long,
)

data class InsightAlbum(
    val albumId: Long,
    val title: String,
    val artist: String,
    val artworkUri: String?,
    val plays: Int,
    val listenedMs: Long,
)

data class InsightGenre(val name: String, val plays: Int, val listenedMs: Long)

/** Songs heard for the first time ever inside the range. */
data class InsightDiscovery(val newSongs: Int, val newSongMs: Long)

data class ListeningInsight(
    val range: InsightRange,
    val window: InsightWindow,
    val totals: InsightTotals,
    val previous: InsightTotals?,
    val discovery: InsightDiscovery?,
    val days: List<InsightDay>,
    /** Listened time per local hour, index 0 = 00:00. */
    val hourMs: List<Long>,
    /** Listened time per weekday, index 0 = Monday. */
    val weekdayMs: List<Long>,
    val sessions: Int,
    val longestStreak: Int,
    val currentStreak: Int,
    val firstPlayDay: LocalDate?,
    val songs: List<InsightSong>,
    val artists: List<InsightArtist>,
    val albums: List<InsightAlbum>,
    val genres: List<InsightGenre>,
) {
    val isEmpty: Boolean get() = totals.starts == 0

    /** Change in listened time against the same elapsed stretch of the previous period; null when there is nothing to compare. */
    val trend: Float?
        get() {
            val before = previous?.listenedMs ?: return null
            return if (before <= 0L) null else (totals.listenedMs - before).toFloat() / before
        }

    val activeDays: Int get() = days.count { it.listenedMs > 0L }

    /** Days the range has covered so far, from its first day (or the first play ever, for All time) through today. */
    val daysCovered: Int
        get() {
            val from = listOfNotNull(window.firstDay, firstPlayDay).maxOrNull() ?: return activeDays
            return (window.today.toEpochDay() - from.toEpochDay() + 1).toInt().coerceAtLeast(1)
        }

    val averageSessionMs: Long get() = if (sessions > 0) totals.listenedMs / sessions else 0L

    val peakHour: Int? get() = hourMs.peakIndex()

    val peakWeekday: DayOfWeek? get() = weekdayMs.peakIndex()?.let { DayOfWeek.of(it + 1) }

    val busiestDay: InsightDay? get() = days.filter { it.listenedMs > 0L }.maxByOrNull { it.listenedMs }

    val discoveryRate: Float?
        get() {
            val found = discovery ?: return null
            return if (totals.songs > 0) found.newSongs.coerceAtMost(totals.songs).toFloat() / totals.songs else null
        }
}

private fun List<Long>.peakIndex(): Int? {
    var best = -1
    var bestValue = 0L
    forEachIndexed { index, value ->
        if (value > bestValue) {
            best = index
            bestValue = value
        }
    }
    return best.takeIf { it >= 0 }
}

/** Longest run of consecutive days in [days], which must be sorted ascending without duplicates. */
fun longestStreak(days: List<LocalDate>): Int {
    var longest = 0
    var run = 0
    var previous: LocalDate? = null
    days.forEach { day ->
        run = if (previous != null && day.toEpochDay() - previous!!.toEpochDay() == 1L) run + 1 else 1
        longest = maxOf(longest, run)
        previous = day
    }
    return longest
}

/**
 * Consecutive listening days ending today. A day without music yet does not break the streak until it is
 * over, so a streak still counts from yesterday in the morning.
 */
fun currentStreak(days: Set<LocalDate>, today: LocalDate): Int {
    var cursor = if (today in days) today else today.minusDays(1)
    var count = 0
    while (cursor in days) {
        count++
        cursor = cursor.minusDays(1)
    }
    return count
}

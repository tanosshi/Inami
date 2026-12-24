package com.tanos.inami.feature.library.home

import com.tanos.inami.feature.library.browse.LibraryFilterMode
import com.tanos.inami.feature.library.browse.LibraryFilterOption
import com.tanos.inami.feature.library.browse.matches
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The filters chosen for a history list, with the liked songs when one of them needs those. */
internal data class HistoryFilter(
    val options: Set<LibraryFilterOption> = emptySet(),
    val mode: LibraryFilterMode = LibraryFilterMode.AND,
    val likedIds: Set<Long> = emptySet(),
)

internal fun filteredHistoryEntries(
    entries: List<HistoryEntryUi>,
    filter: HistoryFilter,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): List<HistoryEntryUi> {
    if (filter.options.isEmpty() || entries.isEmpty()) return entries
    val weekStart = today.minusDays(DAYS_BEFORE_TODAY_IN_WEEK).atStartOfDay(zone).toInstant().toEpochMilli()
    val monthAgo = today.minusMonths(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val likedKeys = if (LibraryFilterOption.LIKED in filter.options && entries.any { it.fromLastFm }) {
        // A scrobble has no library id, so it counts as liked when the same song is listed as a liked device play.
        entries.filter { it.isLikedIn(filter.likedIds) }.mapTo(HashSet()) { it.matchKey() }
    } else {
        emptySet()
    }
    val repeatedKeys = if (LibraryFilterOption.ON_REPEAT in filter.options) repeatedPlays(entries, zone) else emptySet()

    return entries.filter { entry ->
        filter.options.matches(filter.mode) { option ->
            val playedAt = entry.playedAtMillis
            when (option) {
                LibraryFilterOption.LIKED ->
                    entry.isLikedIn(filter.likedIds) || entry.fromLastFm && entry.matchKey() in likedKeys
                LibraryFilterOption.PLAYED_THIS_WEEK -> playedAt != null && playedAt >= weekStart
                LibraryFilterOption.ON_REPEAT -> entry.stableKey in repeatedKeys
                LibraryFilterOption.LATE_NIGHT -> playedAt != null &&
                    Instant.ofEpochMilli(playedAt).atZone(zone).hour.let { it >= NIGHT_START_HOUR || it < NIGHT_END_HOUR }
                LibraryFilterOption.TEN_PLUS_PLAYS -> (entry.playCount ?: 0) >= FREQUENT_PLAYS
                LibraryFilterOption.OVER_A_MONTH_AGO -> playedAt != null && playedAt < monthAgo
                LibraryFilterOption.DOWNLOADED,
                LibraryFilterOption.NEVER_PLAYED,
                LibraryFilterOption.ADDED_TODAY,
                LibraryFilterOption.ADDED_THIS_WEEK,
                LibraryFilterOption.DUPLICATES,
                -> true
            }
        }
    }
}

private fun HistoryEntryUi.isLikedIn(likedIds: Set<Long>): Boolean = !fromLastFm && songId in likedIds

/** Row keys of songs played at least [REPEAT_PLAYS] times on the same day. */
private fun repeatedPlays(entries: List<HistoryEntryUi>, zone: ZoneId): Set<String> = entries
    .filter { it.playedAtMillis != null }
    .groupBy { it.matchKey() to Instant.ofEpochMilli(it.playedAtMillis ?: 0L).atZone(zone).toLocalDate() }
    .values
    .filter { it.size >= REPEAT_PLAYS }
    .flatMapTo(HashSet()) { plays -> plays.map(HistoryEntryUi::stableKey) }

private const val DAYS_BEFORE_TODAY_IN_WEEK = 6L
private const val NIGHT_START_HOUR = 22
private const val NIGHT_END_HOUR = 5
private const val FREQUENT_PLAYS = 10
private const val REPEAT_PLAYS = 3

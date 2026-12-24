package com.tanos.inami.feature.library.home

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.tanos.inami.feature.library.browse.LibrarySortDirection
import com.tanos.inami.feature.library.browse.LibrarySortField
import com.tanos.inami.feature.library.browse.LibrarySortFilterState
import com.tanos.inami.model.HistorySongPlayCount
import com.tanos.inami.model.RecentPlay
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningHistoryTest {
    @Test
    fun `default sort follows mode`() {
        assertEquals(LibrarySortField.LAST_PLAYED, defaultHistorySort(ListeningHistoryMode.RECENTLY_PLAYED).field)
        assertEquals(LibrarySortField.MOST_PLAYED, defaultHistorySort(ListeningHistoryMode.MOST_PLAYED).field)
        assertEquals(
            LibrarySortDirection.DESCENDING,
            defaultHistorySort(ListeningHistoryMode.MOST_PLAYED).direction,
        )
    }

    @Test
    fun `local date range uses next local midnight`() {
        val date = LocalDate.of(2026, 3, 29)
        val zone = ZoneId.of("Europe/Berlin")
        val range = localDateEpochRange(date, zone)

        assertEquals(date.atStartOfDay(zone).toEpochSecond(), range.startInclusiveSec)
        assertEquals(date.plusDays(1).atStartOfDay(zone).toEpochSecond(), range.endExclusiveSec)
        assertEquals(23 * 60 * 60L, range.endExclusiveSec - range.startInclusiveSec)
    }

    @Test
    fun `future date is rejected`() {
        val today = LocalDate.of(2026, 8, 8)
        assertTrue(isSelectableHistoryDate(today, today))
        assertTrue(isSelectableHistoryDate(today.minusDays(1), today))
        assertFalse(isSelectableHistoryDate(today.plusDays(1), today))
    }

    @Test
    fun `recent duplicate songs keep event identity`() {
        val first = recentPlayToUi(recent(eventId = 11, songId = 7))
        val second = recentPlayToUi(recent(eventId = 12, songId = 7))

        assertEquals(first.songId, second.songId)
        assertNotEquals(first.stableKey, second.stableKey)
    }

    @Test
    fun `most played uses one stable song identity`() {
        val entry = mostPlayedToUi(
            HistorySongPlayCount(7, "Title", "Artist", "Album", null, 9, 100),
        )

        assertEquals("song:7", entry.stableKey)
        assertEquals(9, entry.playCount)
    }

    @Test
    fun `sorting and lazy indexes use current rendered order`() {
        val older = entry("event:1", playedAtMillis = 100)
        val newer = entry("event:2", playedAtMillis = 200)
        val sort = LibrarySortFilterState(
            field = LibrarySortField.LAST_PLAYED,
            direction = LibrarySortDirection.DESCENDING,
        )
        val sorted = sortedHistoryEntries(listOf(older, newer), sort)
        val state = ListeningHistoryUiState(items = sorted, isLoading = false, activeSort = sort)
        val rows = historyRenderedRows(ListeningHistoryMode.RECENTLY_PLAYED, state)
        val indexes = historyEntryLazyIndexes(state, rows)

        assertEquals(listOf(newer, older), sorted)
        assertTrue(rows.first() is HistoryRenderedRow.DateHeader)
        assertEquals(2, indexes[newer.stableKey])
        assertEquals(3, historyEntryLazyIndexes(state.copy(lastFmAvailable = true), rows)[newer.stableKey])
        assertTrue(indexes.getValue(older.stableKey) > indexes.getValue(newer.stableKey))
    }

    @Test
    fun `every entry is rendered as a list row`() {
        val first = entry("event:1", 200)
        val second = entry("event:2", 100).copy(isPlayingNow = true)
        val state = ListeningHistoryUiState(
            mode = ListeningHistoryMode.MOST_PLAYED,
            items = listOf(first, second),
            isLoading = false,
            activeSort = defaultHistorySort(ListeningHistoryMode.MOST_PLAYED),
        )
        val rows = historyRenderedRows(ListeningHistoryMode.MOST_PLAYED, state)

        assertEquals(listOf(first, second), rows.filterIsInstance<HistoryRenderedRow.Entry>().map { it.entry })
    }

    private fun recent(eventId: Long, songId: Long) = RecentPlay(
        eventId = eventId,
        songId = songId,
        title = "Title",
        artist = "Artist",
        album = "Album",
        artworkUri = null,
        playedAtSec = 100,
    )

    private fun entry(stableKey: String, playedAtMillis: Long) = HistoryEntryUi(
        stableKey = stableKey,
        songId = stableKey.last().digitToInt().toLong(),
        title = stableKey,
        artist = "Artist",
        album = "Album",
        artwork = null,
        trailingInfo = "10:00",
        playedAtMillis = playedAtMillis,
    )
}

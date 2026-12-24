package com.tanos.inami.feature.library.home

import com.tanos.inami.feature.library.browse.LibraryEntityType
import com.tanos.inami.feature.library.browse.LibraryFilterMode
import com.tanos.inami.feature.library.browse.LibraryFilterOption
import com.tanos.inami.feature.library.browse.availableFilters
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryFilterTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val today = LocalDate.of(2026, 12, 24)

    @Test
    fun `both history screens offer filters`() {
        assertTrue(LibraryEntityType.RECENT_HISTORY.availableFilters().isNotEmpty())
        assertTrue(LibraryEntityType.MOST_HISTORY.availableFilters().isNotEmpty())
    }

    @Test
    fun `week and month filters follow local days`() {
        val entries = listOf(
            entry("first of week", today.minusDays(6).atStartOfDay()),
            entry("before week", today.minusDays(7).atTime(23, 59)),
            entry("old", today.minusMonths(1).minusDays(1).atTime(12, 0)),
            entry("no date", null),
        )

        assertEquals(listOf("first of week"), shown(entries, LibraryFilterOption.PLAYED_THIS_WEEK))
        assertEquals(listOf("old"), shown(entries, LibraryFilterOption.OVER_A_MONTH_AGO))
    }

    @Test
    fun `late night runs from ten to five`() {
        val entries = listOf(21 to 59, 22 to 0, 4 to 59, 5 to 0)
            .map { (hour, minute) -> entry("$hour:$minute", today.atTime(hour, minute)) }

        assertEquals(listOf("22:0", "4:59"), shown(entries, LibraryFilterOption.LATE_NIGHT))
    }

    @Test
    fun `on repeat needs three plays on one day`() {
        val sameDay = List(3) { entry("a$it", today.atTime(10 + it, 0), title = "Loop") }
        val spread = List(3) { entry("b$it", today.minusDays(it.toLong()).atTime(10, 0), title = "Spread") }

        assertEquals(listOf("a0", "a1", "a2"), shown(sameDay + spread, LibraryFilterOption.ON_REPEAT))
    }

    @Test
    fun `liked covers the scrobbles of a liked song only`() {
        val entries = listOf(
            entry("device", today.atTime(9, 0), title = "Loved", songId = 1),
            entry("scrobble", today.atTime(12, 0), title = "Loved", songId = LAST_FM_SONG_ID, fromLastFm = true),
            entry("other", today.atTime(13, 0), title = "Other", songId = LAST_FM_SONG_ID, fromLastFm = true),
        )

        assertEquals(listOf("device", "scrobble"), shown(entries, LibraryFilterOption.LIKED))
    }

    @Test
    fun `match mode joins filters`() {
        val entries = listOf(
            entry("both", today.atTime(9, 0), songId = 1, playCount = 10),
            entry("liked", today.atTime(9, 0), songId = 1, playCount = 9),
            entry("frequent", today.atTime(9, 0), songId = 2, playCount = 30),
        )
        val options = arrayOf(LibraryFilterOption.LIKED, LibraryFilterOption.TEN_PLUS_PLAYS)

        assertEquals(listOf("both"), shown(entries, *options))
        assertEquals(listOf("both", "liked", "frequent"), shown(entries, *options, mode = LibraryFilterMode.OR))
    }

    private fun shown(
        entries: List<HistoryEntryUi>,
        vararg options: LibraryFilterOption,
        mode: LibraryFilterMode = LibraryFilterMode.AND,
    ) = filteredHistoryEntries(entries, HistoryFilter(options.toSet(), mode, likedIds = setOf(1L)), today, zone)
        .map(HistoryEntryUi::stableKey)

    private fun entry(
        key: String,
        playedAt: LocalDateTime?,
        title: String = key,
        songId: Long = 7,
        playCount: Int? = null,
        fromLastFm: Boolean = false,
    ) = HistoryEntryUi(
        stableKey = key,
        songId = songId,
        title = title,
        artist = "Artist",
        album = null,
        artwork = null,
        trailingInfo = "",
        playCount = playCount,
        playedAtMillis = playedAt?.atZone(zone)?.toInstant()?.toEpochMilli(),
        fromLastFm = fromLastFm,
    )
}

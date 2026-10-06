package com.tanos.inami.feature.library.home

import com.tanos.inami.model.Song
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentlyAddedGroupingTest {

    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 10, 6)

    private fun songAddedDaysAgo(id: Long, days: Long) = Song(
        id = id,
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        durationMs = 0L,
        sourceUri = "content://$id",
        dateAddedSec = if (days < 0) 0L else today.minusDays(days).atStartOfDay(zone).toEpochSecond(),
    )

    @Test
    fun groupsKeepOrderAndUseRelativeThenMonthLabels() {
        val songs = listOf(
            songAddedDaysAgo(1, 0),
            songAddedDaysAgo(2, 1),
            songAddedDaysAgo(3, 4),
            songAddedDaysAgo(4, 20),
            songAddedDaysAgo(5, 60),
            songAddedDaysAgo(6, -1),
        )

        val groups = groupRecentlyAdded(songs, today, zone)

        assertEquals(
            listOf("Today", "Yesterday", "This week", "This month", "August 2026", "Earlier"),
            groups.map { it.label },
        )
        assertEquals(songs.map { it.id }, groups.flatMap { group -> group.songs.map { it.id } })
    }
}

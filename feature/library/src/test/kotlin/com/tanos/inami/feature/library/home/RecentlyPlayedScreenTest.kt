package com.tanos.inami.feature.library.home

import com.tanos.inami.model.SongListItem
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentlyPlayedScreenTest {

    @Test
    fun `filter keeps database recent order and removes unplayed songs`() {
        val newest = song(3, "Newest")
        val older = song(2, "Older")
        val unplayed = song(1, "Unplayed")

        val result = filterRecentlyPlayedSongs(
            songs = listOf(newest, older, unplayed),
            playedIds = setOf(2, 3),
        )

        assertEquals(listOf(newest, older), result)
    }

    private fun song(id: Long, title: String) = SongListItem(
        id = id,
        title = title,
        artist = "Artist",
        album = "Album",
        durationMs = 180_000,
        artworkUri = null,
    )
}

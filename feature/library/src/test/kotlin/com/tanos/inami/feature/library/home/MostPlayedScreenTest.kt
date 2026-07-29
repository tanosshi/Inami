package com.tanos.inami.feature.library.home

import com.tanos.inami.model.SongListItem
import org.junit.Assert.assertEquals
import org.junit.Test

class MostPlayedScreenTest {

    @Test
    fun `filter keeps play-count order and removes unplayed songs`() {
        val mostPlayed = song(3, "Most played")
        val lessPlayed = song(2, "Less played")
        val unplayed = song(1, "Unplayed")

        val result = filterMostPlayedSongs(
            songs = listOf(mostPlayed, lessPlayed, unplayed),
            playedIds = setOf(2, 3),
        )

        assertEquals(listOf(mostPlayed, lessPlayed), result)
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

package com.tanos.inami.feature.library.detail

import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistSongRankingTest {
    @Test
    fun `favorites lead then album disc track order is stable`() {
        val songs = listOf(
            song(1, "Second", "B", track = 2),
            song(2, "Favorite", "Z", track = 4),
            song(3, "First", "B", track = 1),
        )

        assertEquals(listOf(2L, 3L, 1L), rankedArtistSongs(songs, setOf(2L)).map(Song::id))
    }

    private fun song(id: Long, title: String, album: String, track: Int) = Song(
        id = id,
        title = title,
        artist = "Artist",
        album = album,
        durationMs = 1_000,
        trackNumber = track,
        sourceUri = "file:///$id.mp3",
    )
}

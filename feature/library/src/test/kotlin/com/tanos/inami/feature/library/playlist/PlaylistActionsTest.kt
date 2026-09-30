package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistActionsTest {
    @Test
    fun `playlist share text includes ordered tracks`() {
        val playlist = Playlist(id = 7, name = "Road trip", createdAtSec = 1, trackCount = 2)
        val tracks = listOf(
            Song(1, "First", "Artist A", "Album", 1_000, sourceUri = ""),
            Song(2, "Second", "Artist B", "Album", 2_000, sourceUri = ""),
        )

        assertEquals(
            "Road trip\n\nArtist A - First\nArtist B - Second",
            buildPlaylistShareText(playlist, tracks),
        )
    }
}

package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistActionsTest {
    @Test
    fun `playlist actions preserve required order and gate cross sync`() {
        assertEquals(
            listOf(
                "Play",
                "Rename playlist",
                "Change Cover",
                "Cross-sync",
                "Share",
                "Delete playlist",
            ),
            playlistSheetActions(crossSyncEnabled = true).map(PlaylistSheetAction::label),
        )
        assertEquals(
            listOf("Play", "Rename playlist", "Change Cover", "Share", "Delete playlist"),
            playlistSheetActions(crossSyncEnabled = false).map(PlaylistSheetAction::label),
        )
    }

    @Test
    fun `online playlist actions gate download cross sync and delete`() {
        assertEquals(
            listOf("Play", "Download", "Cross-sync", "Share", "Delete playlist"),
            onlinePlaylistSheetActions(
                downloadAvailable = true,
                crossSyncEnabled = true,
                deleteAvailable = true,
            ).map(OnlinePlaylistSheetAction::label),
        )
        assertEquals(
            listOf("Play", "Share"),
            onlinePlaylistSheetActions(
                downloadAvailable = false,
                crossSyncEnabled = false,
                deleteAvailable = false,
            ).map(OnlinePlaylistSheetAction::label),
        )
    }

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

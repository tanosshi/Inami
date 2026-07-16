package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicPlaylist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlinePlaylistStateTest {
    @Test
    fun `different playlist state is hidden while next playlist loads`() {
        val previous = YouTubeMusicPlaylistDetailState(
            playlist = YouTubeMusicPlaylist(id = "previous", title = "Previous"),
            tracks = listOf(
                RemoteTrack(
                    sourceId = "track",
                    title = "Old track",
                    artist = "Artist",
                    durationMs = 1_000,
                    sourceUrl = "https://music.youtube.com/watch?v=track",
                    backend = StreamSource.NEWPIPE,
                ),
            ),
        )

        val current = currentOnlinePlaylistState("next", previous)

        assertTrue(current.loading)
        assertTrue(current.tracks.isEmpty())
        assertEquals(null, current.playlist)
    }

    @Test
    fun `matching playlist state remains visible`() {
        val expected = YouTubeMusicPlaylistDetailState(
            playlist = YouTubeMusicPlaylist(id = "current", title = "Current"),
        )

        assertEquals(expected, currentOnlinePlaylistState("current", expected))
    }
}

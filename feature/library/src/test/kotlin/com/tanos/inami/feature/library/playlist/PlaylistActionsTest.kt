package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistActionsTest {
    private val tracks = listOf(
        Song(1, "First", "Artist A", "Album", 1_000, sourceUri = ""),
        Song(2, "Second", "Artist B", "Album", 2_000, sourceUri = ""),
    )

    @Test
    fun `playlist share text includes ordered tracks`() {
        assertEquals(
            "Road trip\n\nArtist A - First\nArtist B - Second",
            buildPlaylistShareText("Road trip", tracks),
        )
    }

    @Test
    fun `share text keeps online rows and ends with the playlist link`() {
        val online = listOf(
            RemoteTrack(sourceId = "v1", title = "Online", artist = null, sourceUrl = "https://music.youtube.com/watch?v=v1", durationMs = 3_000, backend = StreamSource.NEWPIPE),
        )
        assertEquals(
            "Mix\n\nArtist A - First\nArtist B - Second\nOnline\n\nhttps://music.youtube.com/playlist?list=PL1",
            buildPlaylistShareText("Mix", tracks, online, onlinePlaylistLink("VLPL1")),
        )
    }

    @Test
    fun `a Spotify playlist is shared with its own link and liked songs have none`() {
        assertEquals("https://open.spotify.com/playlist/abc", onlinePlaylistLink("spotify:playlist:abc")?.url)
        assertEquals(null, onlinePlaylistLink("spotify:collection:tracks"))
    }

    @Test
    fun `empty playlist shares only its name`() {
        assertEquals("Empty", buildPlaylistShareText("Empty", emptyList()))
    }
}

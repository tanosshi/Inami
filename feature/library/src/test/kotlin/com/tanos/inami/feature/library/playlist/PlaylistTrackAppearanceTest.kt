package com.tanos.inami.feature.library.playlist

import androidx.compose.ui.text.font.FontWeight
import com.tanos.inami.model.MusicServer
import com.tanos.inami.model.MusicServerKind
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistTrackAppearanceTest {
    @Test
    fun `current playlist track uses bold title`() {
        assertEquals(FontWeight.Bold, playlistTrackFontWeight(isCurrent = true))
        assertEquals(FontWeight.Normal, playlistTrackFontWeight(isCurrent = false))
    }

    @Test
    fun `online playback id matches player media id fallback`() {
        val track = RemoteTrack(
            sourceId = "video-id",
            title = "Track",
            artist = "Artist",
            durationMs = 1_000,
            sourceUrl = "https://music.youtube.com/watch?v=video-id",
            backend = StreamSource.NEWPIPE,
        )

        assertEquals("video-id".hashCode().toLong(), onlineTrackPlaybackSongId(track))
    }

    @Test
    fun `only songs whose server is no longer signed in are marked`() {
        val song = RemoteTrack(
            sourceId = "inami-server://a/song/1", title = "Track", artist = "Artist", durationMs = 1_000,
            sourceUrl = "inami-server://a/song/1", backend = StreamSource.SERVER,
        )
        val other = MusicServer(id = "b", kind = MusicServerKind.JELLYFIN, name = "B", url = "https://b", username = "u")

        assertFalse(song.isOnRemovedServer(servers = null))
        assertFalse(song.isOnRemovedServer(listOf(other, other.copy(id = "a"))))
        assertTrue(song.isOnRemovedServer(listOf(other)))
        assertFalse(song.copy(sourceUrl = "https://music.youtube.com/watch?v=x").isOnRemovedServer(emptyList()))
    }
}

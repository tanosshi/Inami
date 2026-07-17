package com.tanos.inami.feature.library.playlist

import androidx.compose.ui.text.font.FontWeight
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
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
}

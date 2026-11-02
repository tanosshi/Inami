package com.tanos.inami.feature.player

import com.tanos.inami.data.toStreamDownloadRequest
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.StreamLikeDownloadSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamLikeDownloadTest {

    @Test
    fun streamedSong_buildsDownloadFromOriginalSourceUrl() {
        val song = streamedSong()
        val settings = AppSettings(
            downloadTreeUri = "content://downloads",
            defaultDownloadFormat = DownloadFormat.FLAC,
        )

        val request = song.toStreamDownloadRequest(settings)!!

        assertEquals("https://youtube.com/watch?v=track", request.track.sourceUrl)
        assertEquals("Album", request.track.album)
        assertEquals(StreamSource.NEWPIPE, request.track.backend)
        assertEquals(DownloadFormat.FLAC, request.format)
        assertEquals("content://downloads", request.destTreeUri)
    }

    @Test
    fun streamLikeDownloadSource_defaultsToYoutubeMusic() {
        assertEquals(StreamLikeDownloadSource.YOUTUBE_MUSIC, AppSettings().streamLikeDownloadSource)
    }

    @Test
    fun localOrUnconfiguredSong_doesNotBuildDownload() {
        val settings = AppSettings(downloadTreeUri = "content://downloads")

        assertNull(streamedSong().copy(source = SongSource.LOCAL).toStreamDownloadRequest(settings))
        assertNull(streamedSong().copy(streamSourceUrl = null).toStreamDownloadRequest(settings))
        assertNull(streamedSong().toStreamDownloadRequest(AppSettings(downloadTreeUri = null)))
    }

    private fun streamedSong() = Song(
        id = 42L,
        title = "Track",
        artist = "Artist",
        album = "Album",
        durationMs = 180_000L,
        artworkUri = "https://img.example/track.jpg",
        sourceUri = "https://temporary-audio.example/track",
        source = SongSource.STREAM,
        streamSourceUrl = "https://youtube.com/watch?v=track",
        streamSourceBackend = StreamSource.NEWPIPE,
    )
}

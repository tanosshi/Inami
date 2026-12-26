package com.tanos.inami.data.work

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamResult
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.YtDlpResult
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnSourceDownloadTest {
    private val url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
    private val track = RemoteTrack(sourceId = url, sourceUrl = url, title = "Song", artist = "Artist", durationMs = 0L, backend = StreamSource.NEWPIPE)
    private val first = StreamResult(url = "https://one", backend = StreamSource.NEWPIPE)
    private val second = StreamResult(url = "https://two", backend = StreamSource.NEWPIPE)
    private val streams = mockk<StreamingRepository> {
        coEvery { resolveForDownload(track, null) } returns InamiResult.Success(first)
        coEvery { resolveForDownload(track, first) } returns InamiResult.Success(second)
    }

    @Test
    fun `only refusals of a YouTube song are worth another source`() {
        assertTrue(canUseOwnSource(url, "ERROR: [youtube] Sign in to confirm you're not a bot"))
        assertTrue(canUseOwnSource(url, "ERROR: unable to download video data: HTTP Error 403: Forbidden"))
        assertFalse(canUseOwnSource(url, "ERROR: [youtube] Video unavailable"))
        assertFalse(canUseOwnSource(url, "OSError: No space left on device"))
        assertFalse(canUseOwnSource(url, "ERROR: Postprocessing: audio conversion failed"))
        assertFalse(canUseOwnSource("https://soundcloud.com/a/b", "HTTP Error 403"))
    }

    @Test
    fun `a refused address moves on to the next source`() = runTest {
        val asked = mutableListOf<String>()
        val file = downloadFromOwnSource(track, streams, stopped = { false }) { stream ->
            asked += stream.url
            if (stream === first) YtDlpResult.Err("HTTP Error 403: Forbidden") else YtDlpResult.Ok("song.mp3")
        }
        assertEquals("song.mp3", file)
        assertEquals(listOf("https://one", "https://two"), asked)
    }

    @Test
    fun `a cancel stops before the next transfer`() = runTest {
        var cancelled = false
        val file = downloadFromOwnSource(track, streams, stopped = { cancelled }) {
            cancelled = true
            YtDlpResult.Err("HTTP Error 403: Forbidden")
        }
        assertNull(file)
    }
}

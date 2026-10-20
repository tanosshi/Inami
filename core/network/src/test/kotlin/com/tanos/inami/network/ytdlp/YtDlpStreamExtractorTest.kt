package com.tanos.inami.network.ytdlp

import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.YtDlpInfo
import com.tanos.inami.network.YtDlpPlaylistEntry
import com.tanos.inami.network.YtDlpResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class YtDlpStreamExtractorTest {

    @Test
    fun `search maps every flat entry and skips ones without a video id`() = runTest {
        val engine = FakeEngine(
            YtDlpResult.Ok(
                listOf(
                    YtDlpPlaylistEntry("dQw4w9WgXcQ", "First", artist = "A", durationSec = 213),
                    YtDlpPlaylistEntry("https://www.youtube.com/watch?v=9bZkp7q19f0", "Second"),
                    YtDlpPlaylistEntry("not a video", "Broken"),
                ),
            ),
        )

        val tracks = YtDlpStreamExtractor(engine).search("query", limit = 5)

        assertEquals(listOf("First", "Second"), tracks.map { it.title })
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", tracks[0].sourceUrl)
        assertEquals(213_000L, tracks[0].durationMs)
        assertEquals("9bZkp7q19f0", tracks[1].youtubeInfo?.videoId)
    }

    @Test
    fun `search falls back to a single result when flat listing fails`() = runTest {
        val engine = FakeEngine(YtDlpResult.Err("unsupported"))

        val tracks = YtDlpStreamExtractor(engine).search("query", limit = 5)

        assertEquals(listOf("Single"), tracks.map { it.title })
    }

    private class FakeEngine(private val flat: YtDlpResult<List<YtDlpPlaylistEntry>>) : YtDlpEngine {
        override val isInitialized = true
        override suspend fun init() = YtDlpResult.Ok(Unit)
        override suspend fun selfUpdate(nightly: Boolean) = YtDlpResult.Ok("")
        override suspend fun version(): String? = null
        override suspend fun getInfo(sourceUrl: String) =
            YtDlpResult.Ok(YtDlpInfo("https://youtu.be/dQw4w9WgXcQ", "Single", null, null, null, null, null))
        override suspend fun getFlatPlaylist(sourceUrl: String, cookieHeader: String?) = flat
        override suspend fun download(
            sourceUrl: String,
            outputDir: String,
            processId: String,
            audioFormat: String,
            embedThumbnail: Boolean,
            onProgress: (progress: Float, etaSeconds: Long, line: String) -> Unit,
        ): YtDlpResult<String> = YtDlpResult.Err("unused")
        override fun cancel(processId: String) = Unit
    }
}

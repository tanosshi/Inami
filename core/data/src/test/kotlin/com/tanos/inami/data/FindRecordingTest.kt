package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import java.io.IOException
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FindRecordingTest {
    private fun fan(durationMs: Long) = RemoteTrack(
        sourceId = "fan", sourceUrl = "https://soundcloud.com/v/petals", title = "hole - petals", artist = "v",
        durationMs = durationMs, backend = StreamSource.SOUNDCLOUD,
    )

    private val official = RemoteTrack(
        sourceId = "official", sourceUrl = "https://www.youtube.com/watch?v=official", title = "Petals", artist = "Hole",
        durationMs = 329_000L, backend = StreamSource.NEWPIPE, youtubeInfo = YouTubeMusicResultInfo(resultType = "song"),
    )

    private class Sources(
        private val songs: suspend () -> Result<List<RemoteTrack>>,
        private val uploads: InamiResult<List<RemoteTrack>>,
    ) : StreamingRepository by mockk<StreamingRepository>() {
        var uploadSearches = 0

        override suspend fun wantedSongs(query: String, limit: Int) = songs()
        override fun wantedUploads(query: String, limit: Int): Flow<InamiResult<List<RemoteTrack>>> {
            uploadSearches++
            return flowOf(uploads)
        }
    }

    private fun repository(songs: List<RemoteTrack>, uploads: List<RemoteTrack>) =
        Sources({ Result.success(songs) }, InamiResult.Success(uploads))

    private suspend fun StreamingRepository.petals(catalogLengthMs: Long) =
        findRecording("Petals", "Hole", 0L, listOf("Hole Petals")) { catalogLengthMs }?.sourceId

    @Test
    fun `the official song wins over a fan upload that answers first`() = runTest {
        assertEquals("official", repository(listOf(official), listOf(fan(329_000L))).petals(329_240L))
    }

    @Test
    fun `a fan upload plays only at the length of the real song`() = runTest {
        assertNull(repository(emptyList(), listOf(fan(300_000L))).petals(329_240L))
        assertNull(repository(emptyList(), listOf(fan(323_840L))).petals(329_240L))
        assertEquals("fan", repository(emptyList(), listOf(fan(329_500L))).petals(329_240L))
    }

    @Test
    fun `an upload of another length is only offered when asked for, never a labelled version or a clip`() = runTest {
        suspend fun offered(upload: RemoteTrack) =
            repository(emptyList(), listOf(upload)).uploadOfOtherLength("Petals", "Hole", 329_240L, listOf("Hole Petals"))?.sourceId
        assertEquals("fan", offered(fan(425_000L)))
        assertNull(offered(fan(30_000L)))
        assertNull(offered(fan(300_000L).copy(title = "hole - petals (sped up)")))
        assertNull(offered(fan(331_000L).copy(title = "hole - petals (live)")))
    }

    @Test
    fun `a plain upload from the song search needs the right length too`() = runTest {
        assertNull(repository(listOf(fan(300_000L)), emptyList()).petals(329_240L))
        assertEquals("fan", repository(listOf(fan(329_000L)), emptyList()).petals(329_240L))
    }

    @Test
    fun `an official song that names a guest still beats a fan upload`() = runTest {
        val withGuest = official.copy(title = "Petals (feat. Someone)")
        assertEquals("official", repository(listOf(withGuest), listOf(fan(300_000L))).petals(0L))
        assertEquals("official", repository(listOf(withGuest), listOf(fan(329_500L))).petals(329_240L))
    }

    @Test
    fun `a song no catalog knows still plays`() = runTest {
        assertEquals("fan", repository(emptyList(), listOf(fan(300_000L))).petals(0L))
    }

    @Test
    fun `a sure song costs one search`() = runTest {
        val sources = repository(listOf(official), listOf(fan(329_000L)))
        sources.petals(329_240L)
        assertEquals(0, sources.uploadSearches)
    }

    @Test
    fun `a song search that never answers does not hold up a good upload for long`() = runTest {
        val sources = Sources({ awaitCancellation() }, InamiResult.Success(listOf(fan(329_500L))))
        assertEquals("fan", sources.petals(329_240L))
        assertTrue("took $currentTime ms", currentTime <= 4_000L)
    }

    @Test
    fun `no answer from any source is not the same as no such song`() = runTest {
        val down = IOException("down")
        val sources = Sources({ Result.failure(down) }, InamiResult.Error(down))
        val failure = runCatching { sources.petals(0L) }.exceptionOrNull()
        assertTrue("$failure", failure is NoSourceAnsweredException)
        assertNull(repository(emptyList(), emptyList()).petals(0L))
    }
}

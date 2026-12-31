package com.tanos.inami.provider.youtube.network.recovery

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class YouTubeHealthTest {
    private val refused = listOf(IOException("YouTube VISIONOS: Sign in to confirm you're not a bot"))
    private val health = YouTubeHealth { 1_000L }

    private fun fail(videoId: String) {
        refused.forEach { health.sourceFailed(videoId, it) }
        health.songFailed(videoId)
    }

    @Test
    fun `three different songs in a row raise the alarm`() = runTest {
        val alarms = mutableListOf<YouTubeAlarm>()
        val listener = launch(UnconfinedTestDispatcher(testScheduler)) { health.alarms.collect(alarms::add) }

        repeat(5) { fail("same") }
        fail("b")
        health.addressFound("works")
        fail("c")
        fail("d")
        assertEquals(emptyList<YouTubeAlarm>(), alarms)

        fail("e")
        assertEquals(listOf(YouTubeAlarm.SONGS), alarms)
        assertEquals(listOf("e", "d", "c"), health.failedSongs)
        listener.cancel()
    }

    @Test
    fun `songs refused while playing count even though each new address looked fine`() = runTest {
        val alarms = mutableListOf<YouTubeAlarm>()
        val listener = launch(UnconfinedTestDispatcher(testScheduler)) { health.alarms.collect(alarms::add) }

        listOf("a", "b", "c", "c").forEach { song ->
            health.addressFound(song)
            health.playbackRefused(song)
        }
        assertEquals(emptyList<YouTubeAlarm>(), alarms)

        listOf("a", "b").forEach(health::playbackRefused)
        assertEquals(listOf(YouTubeAlarm.SONGS), alarms)
        listener.cancel()
    }

    @Test
    fun `a song queued by name is recognised by the video it plays from`() {
        health.queued("abc", "inami-lookup:song")
        assertTrue(health.isOneOf(listOf("abc"), "inami-lookup:song"))
        assertTrue(health.isOneOf(listOf("jNQXAC9IVRw"), "https://www.youtube.com/watch?v=jNQXAC9IVRw"))
        assertFalse(health.isOneOf(listOf("abc"), "https://soundcloud.com/a/b"))
    }

    @Test
    fun `a song that is gone or a dead connection is not YouTube's fault`() {
        assertTrue(youTubeIsToBlame(refused + SocketTimeoutException("timeout")))
        assertFalse(youTubeIsToBlame(refused + IOException("ERROR: Private video. Sign in if you've been granted access")))
        assertFalse(youTubeIsToBlame(listOf(UnknownHostException("youtubei.googleapis.com"), IOException("DIRECT timed out after 10 s"))))
    }
}

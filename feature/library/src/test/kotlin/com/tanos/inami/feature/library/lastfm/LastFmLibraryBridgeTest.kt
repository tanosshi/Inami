package com.tanos.inami.feature.library.lastfm

import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.OnlineLookup
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LastFmLibraryBridgeTest {
    private val music = mockk<MusicRepository> { every { search(any()) } returns flowOf(emptyList()) }
    private val streaming = mockk<StreamingRepository> { every { isAvailable } returns true }
    private val player = mockk<PlayerController>(relaxed = true)
    private val bridge = LastFmLibraryBridge(music, streaming, player)

    @Test
    fun `an online song reaches the player before any search`() = runTest {
        val queue = slot<List<MediaItemSpec>>()
        every { player.setPendingStreamQueue(capture(queue), 0) } returns Unit

        assertEquals(LastFmLaunchResult.Streaming, bridge.launch("LEMONADE", "Artist", 192_000L, "https://img.test/c.jpg"))

        val queued = queue.captured.single()
        assertEquals("LEMONADE", queued.title)
        assertEquals("https://img.test/c.jpg", queued.artworkUri)
        assertEquals(192_000L, queued.durationMs)
        assertTrue(OnlineLookup.isLookup(queued.sourceUrl.orEmpty()))
        verify(exactly = 0) { streaming.search(any(), any()) }
    }

    @Test
    fun `the newest tap wins when an earlier library check is slower`() = runTest {
        val gate = CompletableDeferred<List<Song>>()
        every { music.search("Slow") } returns flow { emit(gate.await()) }

        val slow = async { bridge.launch("Slow", "Artist") }
        runCurrent()
        bridge.launch("Fast", "Artist")
        gate.complete(emptyList())

        assertEquals(LastFmLaunchResult.Superseded, slow.await())
        verify(exactly = 1) { player.setPendingStreamQueue(any(), any(), any()) }
    }

    @Test
    fun `one slow library lookup does not hold up the next cover`() = runTest {
        val gate = CompletableDeferred<List<Song>>()
        every { music.search("Slow") } returns flow { emit(gate.await()) }

        val covers = async { bridge.localCovers(listOf("Artist" to "Slow", "Artist" to "Fast")) }
        runCurrent()
        verify(exactly = 1) { music.search("Fast") }

        gate.complete(emptyList())
        assertEquals(emptyMap<String, String>(), covers.await())
    }
}

package com.tanos.inami.feature.shell

import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryHandoffPlaylistTest {

    private fun song(id: Long) = Song(
        id = id,
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        durationMs = 100_000L,
        sourceUri = "content://media/$id",
    )

    private val playlistTracks = listOf(song(10), song(11), song(12))

    private fun viewModel(controller: PlayerController) =
        LibraryHandoffViewModel(mockk<MusicRepository>(relaxed = true), controller, mockk(relaxed = true))

    @Test
    fun `playPlaylist queues only the playlist tracks starting at the tapped song`() {
        val queueSlot = slot<List<MediaItemSpec>>()
        val indexSlot = slot<Int>()
        val controller = mockk<PlayerController>(relaxed = true) {
            every { setQueue(capture(queueSlot), capture(indexSlot)) } just Runs
        }

        viewModel(controller).playPlaylist(playlistTracks, songId = 11)

        assertEquals(listOf("10", "11", "12"), queueSlot.captured.map { it.id })
        assertEquals(1, indexSlot.captured)
        verify(exactly = 0) { controller.setShuffleEnabled(any()) }
    }

    @Test
    fun `shufflePlaylist queues only the playlist tracks and enables shuffle`() {
        val queueSlot = slot<List<MediaItemSpec>>()
        val controller = mockk<PlayerController>(relaxed = true) {
            every { setQueue(capture(queueSlot), any()) } just Runs
        }

        viewModel(controller).shufflePlaylist(playlistTracks)

        assertEquals(setOf("10", "11", "12"), queueSlot.captured.map { it.id }.toSet())
        assertEquals(3, queueSlot.captured.size)
        verify(exactly = 1) { controller.setShuffleEnabled(true) }
        verify(exactly = 1) { controller.play() }
    }

    @Test
    fun `playPlaylist with unknown song falls back to the first track`() {
        val indexSlot = slot<Int>()
        val controller = mockk<PlayerController>(relaxed = true) {
            every { setQueue(any(), capture(indexSlot)) } just Runs
        }

        viewModel(controller).playPlaylist(playlistTracks, songId = 999)

        assertEquals(0, indexSlot.captured)
    }

    @Test
    fun `empty playlist is a no-op`() {
        val controller = mockk<PlayerController>(relaxed = true)
        viewModel(controller).shufflePlaylist(emptyList())
        verify(exactly = 0) { controller.setQueue(any(), any()) }
        assertTrue(true)
    }
}

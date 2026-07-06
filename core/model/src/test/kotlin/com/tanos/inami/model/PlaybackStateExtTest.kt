package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackStateExtTest {

    private fun song(id: Long) = Song(
        id = id,
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        durationMs = 100_000L,
        sourceUri = "content://media/$id",
    )

    private fun state(
        count: Int,
        currentIndex: Int,
        playOrder: List<Int> = emptyList(),
        repeatMode: RepeatMode = RepeatMode.OFF,
    ) = PlaybackState(
        currentSong = (0 until count).map(Int::toLong).map(::song).getOrNull(currentIndex),
        queue = (0 until count).map { song(it.toLong()) },
        currentIndex = currentIndex,
        playOrder = playOrder,
        repeatMode = repeatMode,
    )

    @Test
    fun `sequential order walks the raw queue`() {
        val s = state(count = 3, currentIndex = 1)
        assertEquals(2L, s.visualNextSong()?.id)
        assertEquals(0L, s.visualPreviousSong()?.id)
    }

    @Test
    fun `queue edges are walls when repeat is off`() {
        assertNull(state(count = 3, currentIndex = 2).visualNextSong())
        assertNull(state(count = 3, currentIndex = 0).visualPreviousSong())
    }

    @Test
    fun `repeat all wraps both directions`() {
        val last = state(count = 3, currentIndex = 2, repeatMode = RepeatMode.ALL)
        assertEquals(0L, last.visualNextSong()?.id)
        val first = state(count = 3, currentIndex = 0, repeatMode = RepeatMode.ALL)
        assertEquals(2L, first.visualPreviousSong()?.id)
    }

    @Test
    fun `shuffle follows playOrder not raw indices`() {
        // Play order 2 -> 0 -> 1; currently at queue index 0 (middle of the shuffle order).
        val s = state(count = 3, currentIndex = 0, playOrder = listOf(2, 0, 1))
        assertEquals(1L, s.visualNextSong()?.id)
        assertEquals(2L, s.visualPreviousSong()?.id)
    }

    @Test
    fun `shuffle edges respect repeat`() {
        val endOfOrder = state(count = 3, currentIndex = 1, playOrder = listOf(2, 0, 1))
        assertNull(endOfOrder.visualNextSong())
        val wrapped = state(count = 3, currentIndex = 1, playOrder = listOf(2, 0, 1), repeatMode = RepeatMode.ALL)
        assertEquals(2L, wrapped.visualNextSong()?.id)
    }

    @Test
    fun `single song queue wraps to itself only with repeat`() {
        assertNull(state(count = 1, currentIndex = 0).visualNextSong())
        assertEquals(0L, state(count = 1, currentIndex = 0, repeatMode = RepeatMode.ONE).visualNextSong()?.id)
    }

    @Test
    fun `empty queue and invalid index yield nothing`() {
        assertNull(state(count = 0, currentIndex = -1).visualNextSong())
        assertNull(state(count = 3, currentIndex = -1).visualPreviousSong())
    }

    @Test
    fun `playOrder missing the current index falls back to raw order`() {
        val s = state(count = 3, currentIndex = 1, playOrder = listOf(0, 2))
        assertEquals(2L, s.visualNextSong()?.id)
    }
}

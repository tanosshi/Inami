package com.tanos.inami.feature.player.expressive

import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpressivePartsTest {

    @Test
    fun `sound bars have the asked number and stay between nothing and full`() {
        val song = FloatArray(400) { (it % 40) / 40f }
        listOf(12, 24, 48).forEach { count ->
            val bars = soundBars(song, count)
            assertEquals(count, bars.size)
            assertTrue(bars.all { it in 0f..1f })
        }
    }

    @Test
    fun `a song without a waveform still gets its bars`() {
        assertEquals(24, soundBars(FloatArray(0), 24).size)
        assertEquals(24, soundBars(FloatArray(3) { 0.5f }, 24).size)
        assertTrue(soundBars(FloatArray(100), 24).all { it in 0f..1f })
    }

    @Test
    fun `up next follows the shuffled order from the current song on`() {
        val state = PlaybackState(queue = songs(4), currentIndex = 2, playOrder = listOf(3, 2, 0, 1))
        assertEquals(listOf(0, 1), state.upcoming().map { it.index })
    }

    @Test
    fun `up next falls back to the queue when the order does not know the song`() {
        assertEquals(listOf(2, 3), PlaybackState(queue = songs(4), currentIndex = 1, playOrder = listOf(0, 3)).upcoming().map { it.index })
        assertTrue(PlaybackState(queue = songs(2), currentIndex = 1).upcoming().isEmpty())
        assertTrue(PlaybackState().upcoming().isEmpty())
    }

    @Test
    fun `the same song twice in the queue keeps two keys`() {
        val twice = songs(1) + songs(2) + songs(2)
        val keys = PlaybackState(queue = twice, currentIndex = 0).upcoming().map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    private fun songs(count: Int) = List(count) { Song(id = it.toLong(), title = "Song $it", artist = "Artist", album = "Album", durationMs = 1L, sourceUri = "song:$it") }
}

package com.tanos.inami.data.internal

import com.tanos.inami.data.internal.SoundPlaylistPicker.Song
import com.tanos.inami.database.SongSignalRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundPlaylistPickerTest {
    private fun library(size: Int, artists: Int = size) = (0 until size).map { index ->
        val energy = index * 100.0 / (size - 1)
        Song(
            signals = SongSignalRow(
                songId = index + 1L,
                bpm = 70.0 + index % 90,
                confidence = 0.6,
                impact = 0.1,
                brightness = (index * 37 % size).toDouble(),
                density = 0.5,
                loudness = -14.0,
                artist = "artist ${index % artists}",
            ),
            energy = energy,
            artistKey = "artist ${index % artists}",
        )
    }

    @Test
    fun `the limit caps how many playlists are made, highest priority first`() {
        val picks = SoundPlaylistPicker.pick(library(400), limit = 2)
        assertEquals(listOf(SoundPlaylistKind.FULL_ENERGY, SoundPlaylistKind.CALM), picks.map { it.kind })
        picks.forEach { assertTrue(it.songIds.size in 15..50) }
    }

    @Test
    fun `energy lists hold the library's own extremes`() {
        val picks = SoundPlaylistPicker.pick(library(400), limit = 2).associateBy { it.kind }
        assertTrue(picks.getValue(SoundPlaylistKind.FULL_ENERGY).songIds.all { it > 300 })
        assertTrue(picks.getValue(SoundPlaylistKind.CALM).songIds.all { it <= 100 })
    }

    @Test
    fun `one artist never takes over a list`() {
        val picks = SoundPlaylistPicker.pick(library(400, artists = 20), limit = 6)
        picks.forEach { pick ->
            val perArtist = pick.songIds.groupingBy { (it - 1) % 20 }.eachCount()
            assertTrue(perArtist.values.all { it <= 3 })
        }
    }

    @Test
    fun `a song is in at most two playlists`() {
        val uses = SoundPlaylistPicker.pick(library(400), limit = 6).flatMap { it.songIds }.groupingBy { it }.eachCount()
        assertTrue(uses.values.all { it <= 2 })
    }

    @Test
    fun `a small library makes nothing rather than thin lists`() {
        assertTrue(SoundPlaylistPicker.pick(library(14), limit = 6).isEmpty())
    }
}

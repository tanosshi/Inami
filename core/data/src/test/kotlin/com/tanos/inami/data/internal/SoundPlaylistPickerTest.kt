package com.tanos.inami.data.internal

import com.tanos.inami.data.internal.SoundPlaylistPicker.Song
import com.tanos.inami.database.SongSignalRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundPlaylistPickerTest {
    private fun library(size: Int, artists: Int = size, tagged: Boolean = false) = (0 until size).map { index ->
        val energy = index * 100.0 / (size - 1)
        Song(
            signals = SongSignalRow(
                songId = index + 1L,
                bpm = 70.0 + index % 90,
                confidence = 0.6,
                impact = (index * 53 % size).toDouble(),
                brightness = (index * 37 % size).toDouble(),
                density = (index * 71 % size).toDouble(),
                loudness = -14.0,
                artist = "artist ${index % artists}",
            ),
            energy = energy,
            artistKey = "artist ${index % artists}",
            genres = if (tagged) listOf(listOf("Jazz", "Rock", "J-Pop")[index % 3]) else emptyList(),
            year = if (tagged) 1985 + index % 40 else null,
        )
    }

    @Test
    fun `the limit caps how many playlists are made, highest priority first`() {
        val picks = SoundPlaylistPicker.pick(library(400), limit = 2)
        assertEquals(listOf("FULL_ENERGY", "CALM"), picks.map { it.key })
        picks.forEach { assertTrue(it.songIds.size in 15..50) }
    }

    @Test
    fun `energy lists hold the library's own extremes`() {
        val picks = SoundPlaylistPicker.pick(library(400), limit = 2).associateBy { it.key }
        assertTrue(picks.getValue("FULL_ENERGY").songIds.all { it > 300 })
        assertTrue(picks.getValue("CALM").songIds.all { it <= 100 })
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
    fun `a song is in at most three playlists`() {
        val uses = SoundPlaylistPicker.pick(library(400, tagged = true), limit = 24).flatMap { it.songIds }.groupingBy { it }.eachCount()
        assertTrue(uses.values.all { it <= 3 })
    }

    @Test
    fun `a tagged library fills many playlists by sound, genre and decade`() {
        val picks = SoundPlaylistPicker.pick(library(3000, tagged = true), limit = 24)
        assertEquals(24, picks.size)
        assertEquals(24, picks.map { it.name }.distinct().size)
        assertTrue(picks.any { it.key.startsWith("GENRE_") } && picks.any { it.key.startsWith("DECADE_") })
        assertTrue(picks.take(6).map { it.key.substringBefore('_') }.containsAll(listOf("GENRE", "DECADE")))
    }

    @Test
    fun `playlists the user has stay, and deleted ones take no place`() {
        val songs = library(1000, tagged = true)
        val picks = SoundPlaylistPicker.pick(songs, limit = 3, existing = setOf("SLOW_TEMPO", "BRIGHT"), blocked = setOf("FULL_ENERGY"))
        assertEquals(3, picks.size)
        assertEquals(setOf("SLOW_TEMPO", "BRIGHT"), picks.take(2).map { it.key }.toSet())
        assertTrue(picks.none { it.key == "FULL_ENERGY" })
    }

    @Test
    fun `a small library makes nothing rather than thin lists`() {
        assertTrue(SoundPlaylistPicker.pick(library(14), limit = 6).isEmpty())
    }
}

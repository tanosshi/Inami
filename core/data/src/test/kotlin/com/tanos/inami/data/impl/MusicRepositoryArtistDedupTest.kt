package com.tanos.inami.data.impl

import com.tanos.inami.database.SongEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicRepositoryArtistDedupTest {

    @Test
    fun `artist keys ignore case and surrounding whitespace`() {
        assertEquals("adele", " Adele ".artistKey())
        assertEquals("adele".artistId(), "ADELE".artistKey().artistId())
    }

    @Test
    fun `blank artist uses unknown artist key`() {
        assertEquals("unknown artist", " ".artistKey())
        assertEquals("Unknown Artist", listOf(song(artist = " ")).displayArtistName())
    }

    @Test
    fun `display artist keeps first non-blank casing`() {
        val rows = listOf(
            song(artist = "adele"),
            song(artist = "Adele"),
        )

        assertEquals("adele", rows.displayArtistName())
    }

    private fun song(artist: String) = SongEntity(
        mediaUri = "content://song/$artist",
        displayName = "$artist.mp3",
        title = "Hello",
        artist = artist,
        album = "Album",
        durationMs = 1,
    )
}

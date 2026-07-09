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

    @Test
    fun `album keys ignore case and surrounding whitespace`() {
        assertEquals("hello", " Hello ".albumKey())
        assertEquals("hello".albumId(), "HELLO".albumKey().albumId())
    }

    @Test
    fun `blank album uses unknown album key`() {
        assertEquals("unknown album", " ".albumKey())
        assertEquals("Unknown Album", listOf(song(album = " ")).displayAlbumName())
    }

    @Test
    fun `display album keeps first non-blank casing`() {
        val rows = listOf(
            song(album = "hello"),
            song(album = "Hello"),
        )

        assertEquals("hello", rows.displayAlbumName())
    }

    private fun song(
        artist: String = "Artist",
        album: String = "Album",
    ) = SongEntity(
        mediaUri = "content://song/$artist/$album",
        displayName = "$artist-$album.mp3",
        title = "Hello",
        artist = artist,
        album = album,
        durationMs = 1,
    )
}

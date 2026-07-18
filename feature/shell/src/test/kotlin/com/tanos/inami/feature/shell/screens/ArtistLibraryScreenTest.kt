package com.tanos.inami.feature.shell.screens

import com.tanos.inami.feature.shell.artistHasMoreSongs
import com.tanos.inami.model.Album
import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistLibraryScreenTest {
    @Test
    fun `tracks group by album and sort numbered before unnumbered`() {
        val album = Album(1, "Album", 2, "Artist", year = 2024)
        val groups = artistAlbumGroups(
            songs = listOf(
                song(1, "Zulu", 0),
                song(2, "Second", 2),
                song(3, "First", 1),
                song(4, "Alpha", 0),
            ),
            albums = listOf(album),
            sort = ArtistAlbumSort.YEAR,
        )

        assertEquals(listOf("First", "Second", "Alpha", "Zulu"), groups.single().songs.map(Song::title))
    }

    @Test
    fun `year sort places unknown albums first`() {
        val albums = listOf(
            Album(1, "Recent", 2, "Artist", year = 2024),
            Album(2, "Unknown", 2, "Artist", year = null),
            Album(3, "Old", 2, "Artist", year = 1999),
        )
        val songs = albums.mapIndexed { index, album ->
            song(index.toLong(), "Song $index", 1, album.name)
        }

        val groups = artistAlbumGroups(songs, albums, ArtistAlbumSort.YEAR)

        assertEquals(listOf("Unknown", "Old", "Recent"), groups.map { it.album.name })
    }

    @Test
    fun `online pagination stops when a larger request adds no songs`() {
        assertTrue(artistHasMoreSongs(previousSize = 0, resultSize = 5, requestedLimit = 5, maxLimit = 50))
        assertTrue(artistHasMoreSongs(previousSize = 5, resultSize = 10, requestedLimit = 10, maxLimit = 50))
        assertFalse(artistHasMoreSongs(previousSize = 10, resultSize = 10, requestedLimit = 15, maxLimit = 50))
        assertFalse(artistHasMoreSongs(previousSize = 45, resultSize = 50, requestedLimit = 50, maxLimit = 50))
    }

    @Test
    fun `artist header offset follows both scroll directions and clamps`() {
        assertEquals(-90f, updatedArtistHeaderOffset(0f, -90f, 180f))
        assertEquals(-180f, updatedArtistHeaderOffset(-90f, -180f, 180f))
        assertEquals(-90f, updatedArtistHeaderOffset(-180f, 90f, 180f))
        assertEquals(0f, updatedArtistHeaderOffset(-90f, 180f, 180f))
    }

    private fun song(
        id: Long,
        title: String,
        track: Int,
        album: String = "Album",
    ) = Song(
        id = id,
        title = title,
        artist = "Artist",
        album = album,
        durationMs = 1,
        trackNumber = track,
        sourceUri = "content://song/$id",
    )
}

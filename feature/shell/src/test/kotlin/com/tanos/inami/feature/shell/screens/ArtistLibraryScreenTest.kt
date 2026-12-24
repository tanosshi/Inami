package com.tanos.inami.feature.shell.screens

import com.tanos.inami.feature.shell.ArtistMusicRow
import com.tanos.inami.feature.shell.ArtistMusicSort
import com.tanos.inami.feature.shell.artistHasMoreSongs
import com.tanos.inami.feature.shell.artistLibraryPage
import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistLibraryScreenTest {
    @Test
    fun `tracks group by album in disc order and sort numbered before unnumbered`() {
        val page = page(
            listOf(
                song(1, "Zulu", 0),
                song(2, "Second", 2),
                song(3, "First", 1),
                song(4, "Alpha", 0),
                song(5, "Disc two", 1).copy(discNumber = 2),
            ),
        )

        assertEquals(listOf("First", "Second", "Alpha", "Zulu", "Disc two"), page.songs.map(Song::title))
    }

    @Test
    fun `newest albums come first and unknown years last in both directions`() {
        val songs = listOf(
            song(1, "A", 1, "Recent", 2024),
            song(2, "B", 1, "Undated", 0),
            song(3, "C", 1, "Old", 1999),
        )

        assertEquals(listOf("Recent", "Old", "Undated"), page(songs).albums.map { it.album.name })
        assertEquals(
            listOf("Old", "Recent", "Undated"),
            page(songs, ArtistMusicSort.OLDEST).albums.map { it.album.name },
        )
    }

    @Test
    fun `songs without an album tag stay in the list and open no album page`() {
        val page = page(listOf(song(1, "Loose", 0, ""), song(2, "Tagless", 0, "<unknown>")))

        assertEquals(2, page.songs.size)
        assertNull(page.albums.single().albumId)
        assertFalse(page.albums.single().release.hasPage)
        assertEquals(3, page.rows.size)
        assertTrue(page.rows.first() is ArtistMusicRow.ReleaseHeader)
    }

    @Test
    fun `online pagination stops when a larger request adds no songs`() {
        assertTrue(artistHasMoreSongs(previousSize = 0, resultSize = 5, requestedLimit = 5, maxLimit = 50))
        assertTrue(artistHasMoreSongs(previousSize = 5, resultSize = 10, requestedLimit = 10, maxLimit = 50))
        assertFalse(artistHasMoreSongs(previousSize = 10, resultSize = 10, requestedLimit = 15, maxLimit = 50))
        assertFalse(artistHasMoreSongs(previousSize = 45, resultSize = 50, requestedLimit = 50, maxLimit = 50))
    }

    private fun page(songs: List<Song>, sort: ArtistMusicSort = ArtistMusicSort.NEWEST) = artistLibraryPage(songs, 2, sort)

    private fun song(
        id: Long,
        title: String,
        track: Int,
        album: String = "Album",
        year: Int = 0,
    ) = Song(
        id = id,
        title = title,
        artist = "Artist",
        album = album,
        durationMs = 1,
        trackNumber = track,
        year = year,
        sourceUri = "content://song/$id",
    )
}

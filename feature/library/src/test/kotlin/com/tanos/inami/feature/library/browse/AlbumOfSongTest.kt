package com.tanos.inami.feature.library.browse

import com.tanos.inami.model.Album
import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlbumOfSongTest {
    private val albums = listOf(
        Album(id = 1, name = "Greatest Hits", artistId = 1, artistName = "Queen"),
        Album(id = 2, name = "Greatest Hits", artistId = 2, artistName = "ABBA", mergedIds = listOf(20)),
        Album(id = 3, name = "Origins", artistId = 3, artistName = "Imagine Dragons"),
    )

    private fun song(artist: String, album: String, albumId: Long? = null) =
        Song(9, "Song", artist, album, 1_000, sourceUri = "", albumId = albumId)

    @Test
    fun `the album id wins over the names, also when albums were merged`() {
        assertEquals(1L, albums.holding(song("Someone else", "Renamed", albumId = 1))?.id)
        assertEquals(2L, albums.holding(song("Someone else", "Renamed", albumId = 20))?.id)
    }

    @Test
    fun `without an id the name and artist decide`() {
        assertEquals(2L, albums.holding(song("abba", "greatest hits"))?.id)
        assertEquals(3L, albums.holding(song("Imagine Dragons, Elisa", "Origins"))?.id)
    }

    @Test
    fun `another artist's album of the same name is never opened`() {
        assertNull(albums.holding(song("Bob Marley", "Greatest Hits")))
        assertNull(albums.holding(song("Queen", "")))
    }
}

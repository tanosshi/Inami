package com.tanos.inami.data.internal

import com.tanos.inami.model.Album
import org.junit.Assert.assertEquals
import org.junit.Test

class AlbumMergingTest {

    private fun album(id: Long, name: String, artist: String, tracks: Int, year: Int? = null, artwork: String? = null) =
        Album(id = id, name = name, artistId = id * 10, artistName = artist, year = year, artworkUri = artwork, trackCount = tracks)

    @Test
    fun `multi artist credit picks its lead artist regardless of song counts`() {
        val albums = listOf(
            album(1, "Night Drive", "abc1", tracks = 3),
            album(2, "Night Drive", "abc1, def2", tracks = 2),
            album(3, "Night Drive", "def2", tracks = 6),
        )

        val merged = AlbumMerging.merge(albums, mapOf("abc1" to 4, "def2" to 400), mapOf("abc1" to 10L, "def2" to 30L))

        assertEquals(1, merged.size)
        assertEquals("abc1", merged.single().artistName)
        assertEquals(1L, merged.single().id)
        assertEquals(11, merged.single().trackCount)
        assertEquals(listOf(1L, 2L, 3L), merged.single().mergedIds)
    }

    @Test
    fun `single artist entries go to the artist with most library songs`() {
        val albums = listOf(
            album(1, "Skyline", "Mira", tracks = 9, year = 2021),
            album(2, "skyline", "Jonas", tracks = 1, year = 2021),
        )

        val merged = AlbumMerging.merge(albums, mapOf("mira" to 12, "jonas" to 80), emptyMap())

        assertEquals("Jonas", merged.single().artistName)
        assertEquals(2L, merged.single().id)
        assertEquals(10, merged.single().trackCount)
    }

    @Test
    fun `same title from unrelated artists stays separate`() {
        val albums = listOf(
            album(1, "Greatest Hits", "Queen", tracks = 17, year = 1981, artwork = "a"),
            album(2, "Greatest Hits", "ABBA", tracks = 14, year = 1975, artwork = "b"),
        )

        assertEquals(albums, AlbumMerging.merge(albums, emptyMap(), emptyMap()))
    }

    @Test
    fun `unknown album placeholders are never merged`() {
        val albums = listOf(
            album(1, "Unknown Album", "A", tracks = 2, year = 2020),
            album(2, "Unknown Album", "B", tracks = 2, year = 2020),
        )

        assertEquals(albums, AlbumMerging.merge(albums, emptyMap(), emptyMap()))
    }

    @Test
    fun `member ids resolve from any merged id`() {
        val merged = AlbumMerging.merge(
            listOf(album(1, "X", "a, b", tracks = 1), album(2, "X", "b", tracks = 1)),
            emptyMap(),
            emptyMap(),
        )

        assertEquals(listOf(1L, 2L), AlbumMerging.memberIds(2L, merged))
        assertEquals(listOf(7L), AlbumMerging.memberIds(7L, merged))
    }
}

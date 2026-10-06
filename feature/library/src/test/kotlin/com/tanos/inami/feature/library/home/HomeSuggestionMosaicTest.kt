package com.tanos.inami.feature.library.home

import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeSuggestionMosaicTest {
    @Test
    fun `zero suggestions keeps empty layout`() {
        assertEquals(
            SuggestionMosaicLayout(visibleCount = 0, compactCount = 0, bottomCount = 0),
            suggestionMosaicLayout(0),
        )
    }

    @Test
    fun `one to three suggestions use compact row`() {
        assertEquals(
            SuggestionMosaicLayout(visibleCount = 3, compactCount = 3, bottomCount = 0),
            suggestionMosaicLayout(3),
        )
    }

    @Test
    fun `four to nine suggestions use top mosaic and bounded bottom row`() {
        assertEquals(
            SuggestionMosaicLayout(visibleCount = 4, compactCount = 0, bottomCount = 0),
            suggestionMosaicLayout(4),
        )
        assertEquals(
            SuggestionMosaicLayout(visibleCount = 8, compactCount = 0, bottomCount = 4),
            suggestionMosaicLayout(8),
        )
        assertEquals(
            SuggestionMosaicLayout(visibleCount = 9, compactCount = 0, bottomCount = 5),
            suggestionMosaicLayout(12),
        )
    }

    @Test
    fun `distinctAlbumSuggestions filters out songs from the same album or with same artwork`() {
        val song1 = createSong(id = 1, title = "Track 1", album = "Album A", artist = "Artist 1", artwork = "art://album_a")
        val song2 = createSong(id = 2, title = "Track 2", album = "Album A", artist = "Artist 1", artwork = "art://album_a")
        val song3 = createSong(id = 3, title = "Track 1", album = "Album B", artist = "Artist 2", artwork = "art://album_b")
        val song4 = createSong(id = 4, title = "Track 3", album = "Album A", artist = "Artist 1", artwork = "art://album_a")
        val song5 = createSong(id = 5, title = "Track 1", album = "Album C", artist = "Artist 3", artwork = "art://album_c")

        val result = distinctAlbumSuggestions(listOf(song1, song2, song3, song4, song5), limit = 9)

        assertEquals(3, result.size)
        assertEquals(listOf(song1, song3, song5), result)
    }

    @Test
    fun `distinctAlbumSuggestions filters by album name when artwork is null`() {
        val song1 = createSong(id = 1, title = "Track 1", album = "Album A", artist = "Artist 1", artwork = null)
        val song2 = createSong(id = 2, title = "Track 2", album = "Album A", artist = "Artist 1", artwork = null)
        val song3 = createSong(id = 3, title = "Track 1", album = "Album B", artist = "Artist 2", artwork = null)

        val result = distinctAlbumSuggestions(listOf(song1, song2, song3), limit = 9)

        assertEquals(2, result.size)
        assertEquals(listOf(song1, song3), result)
    }

    private fun createSong(
        id: Long,
        title: String,
        album: String,
        artist: String,
        artwork: String?,
    ): Song = Song(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = 200000L,
        artworkUri = artwork,
        sourceUri = "file://$id",
    )
}

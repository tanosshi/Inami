package com.tanos.inami.feature.library.browse

import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistAlbumArtworkFallbackTest {
    @Test
    fun `missing artist image uses artwork from that artist only`() {
        val artist = Artist(id = 7, name = "Artist", imageUri = null)
        val albums = listOf(
            Album(1, "Other", artistId = 8, artistName = "Other", artworkUri = "other"),
            Album(2, "First", artistId = 7, artistName = "Artist", artworkUri = "first"),
            Album(3, "Second", artistId = 7, artistName = "Artist", artworkUri = "second"),
        )

        val result = applyArtistAlbumArtworkFallbacks(listOf(artist), albums).single()

        assertEquals(result.imageUri, applyArtistAlbumArtworkFallbacks(listOf(artist), albums).single().imageUri)
        assertTrue(result.imageUri == "first" || result.imageUri == "second")
    }

    @Test
    fun `existing artist image is preserved`() {
        val artist = Artist(id = 7, name = "Artist", imageUri = "artist-image")
        val album = Album(1, "Album", artistId = 7, artistName = "Artist", artworkUri = "album-image")

        assertEquals(
            "artist-image",
            applyArtistAlbumArtworkFallbacks(listOf(artist), listOf(album)).single().imageUri,
        )
    }

    @Test
    fun `blank artwork and unrelated albums leave fallback empty`() {
        val artist = Artist(id = 7, name = "Artist", imageUri = " ")
        val albums = listOf(
            Album(1, "Blank", artistId = 7, artistName = "Artist", artworkUri = " "),
            Album(2, "Other", artistId = 8, artistName = "Other", artworkUri = "other"),
        )

        assertNull(applyArtistAlbumArtworkFallbacks(listOf(artist), albums).single().imageUri)
    }

    @Test
    fun `album without artist id can match normalized artist name`() {
        val artist = Artist(id = 7, name = "Artist", imageUri = null)
        val album = Album(1, "Album", artistId = null, artistName = " artist ", artworkUri = "fallback")

        assertEquals(
            "fallback",
            applyArtistAlbumArtworkFallbacks(listOf(artist), listOf(album)).single().imageUri,
        )
    }

    @Test
    fun `artist without any album artwork remains unchanged`() {
        val artist = Artist(id = 7, name = "Artist", imageUri = null)

        assertNull(applyArtistAlbumArtworkFallbacks(listOf(artist), emptyList()).single().imageUri)
    }
}

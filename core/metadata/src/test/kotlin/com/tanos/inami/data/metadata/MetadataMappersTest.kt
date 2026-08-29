package com.tanos.inami.data.metadata

import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.data.CommentProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataMappersTest {

    private val result = MetadataResult(
        title = "Title",
        artist = "Artist",
        album = "Album",
        artworkUrl = "https://example.com/art.jpg",
        lyrics = "[00:01.00]hi",
        releaseDate = "2020-01-01",
        genres = listOf("pop", "rock"),
        artistMbid = "mbid-123",
        artistCountry = "US",
        sources = listOf("iTunes song search", "LRCLIB lyrics"),
        notes = listOf("a transient note"),
    )

    @Test
    fun `toEntity joins list fields with commas and keeps scalars`() {
        val entity = result.toEntity(songId = 42L, fetchedAtEpochMs = 1_000L)

        assertEquals(42L, entity.songId)
        assertEquals("Title", entity.title)
        assertEquals("pop,rock", entity.genres)
        assertEquals("iTunes song search,LRCLIB lyrics", entity.sources)
        assertEquals(1_000L, entity.fetchedAtEpochMs)
        assertTrue(entity.enriched)
    }

    @Test
    fun `entity round-trips back to a result`() {
        val roundTripped = result.toEntity(songId = 7L).toResult()

        assertEquals(result.title, roundTripped.title)
        assertEquals(result.artist, roundTripped.artist)
        assertEquals(result.genres, roundTripped.genres)
        assertEquals(result.sources, roundTripped.sources)
        assertEquals(result.artistMbid, roundTripped.artistMbid)
        assertEquals(result.notes, roundTripped.notes)
    }

    @Test
    fun `empty csv columns deserialize to empty lists`() {
        val entity = result.copy(genres = emptyList(), sources = emptyList()).toEntity(1L)
        val back = entity.toResult()
        assertTrue(back.genres.isEmpty())
        assertTrue(back.sources.isEmpty())
    }

    @Test
    fun `empty comments serialize as an attempted empty list`() {
        val entity = result.copy(comments = emptyList(), commentsFetchCompleted = true).toEntity(1L)

        assertEquals("[]", entity.commentsJson)
        assertTrue(entity.toResult().comments.isEmpty())
    }

    @Test
    fun `failed comments fetch remains incomplete`() {
        val entity = result.copy(comments = emptyList(), commentsFetchCompleted = false).toEntity(1L)

        assertEquals(null, entity.commentsJson)
        assertTrue(!entity.toResult().commentsFetchCompleted)
    }

    @Test
    fun `comment playback timestamp round trips through cache`() {
        val comment = EnrichedComment("Test", "user", "text", "avatar", "date", streamPositionMs = 42_000L)

        val back = result.copy(comments = listOf(comment), commentsFetchCompleted = true)
            .toEntity(1L)
            .toResult()

        assertEquals(42_000L, back.comments.single().streamPositionMs)
    }
}

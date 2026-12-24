package com.tanos.inami.data.metadata

import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.EditedField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EnrichedMetadataCacheTest {
    @Test
    fun `partial enrichment preserves lyrics and translations and stores all provider fields`() {
        val old = MetadataCacheEntity(
            songId = 1, title = "Known title", lyrics = "Known lyrics", lyricsOrigin = "LOCAL",
            translatedLyrics = "Translation", translatedLang = "en", translationProvider = "provider",
            artistMbid = "artist-id", sources = "old",
        )
        val fetched = MetadataCacheEntity(
            songId = 1, title = " ", artistCountry = "JP", popularity = 0.8,
            listeners = 123L, trackBigInfo = "Description", wikidataId = "Q123", sources = "new",
        ).toResult()
        val merged = mergeEnrichedMetadata(1, old, fetched, 99)
        assertEquals("Known title", merged.title)
        assertEquals("Known lyrics", merged.lyrics)
        assertEquals("LOCAL", merged.lyricsOrigin)
        assertEquals("Translation", merged.translatedLyrics)
        assertEquals("artist-id", merged.artistMbid)
        assertEquals("JP", merged.artistCountry)
        assertEquals(123L, merged.listeners)
        assertEquals("Description", merged.trackBigInfo)
        assertEquals("Q123", merged.wikidataId)
        assertEquals("old,new", merged.sources)
        assertEquals(99L, merged.fetchedAtEpochMs)
    }

    @Test
    fun `changed lyrics clear stale translations`() {
        val old = MetadataCacheEntity(
            songId = 1, lyrics = "Old", translatedLyrics = "Stale", translatedLang = "en",
            translationProvider = "provider",
        )
        val merged = mergeEnrichedMetadata(1, old, old.toResult().copy(lyrics = "New"))
        assertEquals("New", merged.lyrics)
        assertNull(merged.translatedLyrics)
        assertNull(merged.translatedLang)
        assertNull(merged.translationProvider)
    }

    @Test
    fun `what a person typed survives a lookup and everything else is updated`() {
        val old = MetadataCacheEntity(
            songId = 1, title = "Mine", artist = "Old artist", genres = "My genre", releaseDate = "1999",
            editedFields = EditedField.encode(setOf(EditedField.TITLE, EditedField.GENRES)),
        )
        val fetched = MetadataCacheEntity(
            songId = 1, title = "Theirs", artist = "Artist", genres = "Pop", releaseDate = "2001",
        ).toResult()

        val merged = mergeEnrichedMetadata(1, old, fetched)
        assertEquals("Mine", merged.title)
        assertEquals("My genre", merged.genres)
        assertEquals("Artist", merged.artist)
        assertEquals("2001", merged.releaseDate)
        assertEquals(old.editedFields, merged.editedFields)

        val applied = fetched.withoutEdited(EditedField.decode(merged.editedFields))
        assertNull(applied.title)
        assertEquals(emptyList<String>(), applied.genres)
        assertEquals("Artist", applied.artist)
    }

    @Test
    fun `asking again forgets only the kinds that were asked for`() {
        val stored = MetadataCacheEntity(songId = 1, lyrics = "La", artworkUrl = "https://cover", genres = "Pop").toResult()

        val result = stored.forgetting(setOf(CustomProviderCategory.LYRICS))
        assertNull(result.lyrics)
        assertEquals("https://cover", result.artworkUrl)
        assertEquals(listOf("Pop"), result.genres)
    }
}

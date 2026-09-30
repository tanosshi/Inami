package com.tanos.inami.data.metadata

import com.tanos.inami.database.MetadataCacheEntity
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
}

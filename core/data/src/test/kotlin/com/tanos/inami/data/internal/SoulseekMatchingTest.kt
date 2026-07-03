package com.tanos.inami.data.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoulseekMatchingTest {

    @Test
    fun `buildQuery strips noise and duplicated artist`() {
        val query = SoulseekMatching.buildQuery(
            artist = "Artist",
            title = "Artist - Song (Official Music Video) [HD Remaster]",
        )
        assertEquals("artist song", query)
    }

    @Test
    fun `normalizeArtistTitle drops trailing music word from artist`() {
        val (artist, _) = SoulseekMatching.normalizeArtistTitle("Bob Music", "Bob - Song")
        assertEquals("bob", SoulseekMatching.cleanForMatch(artist))
    }

    @Test
    fun `normalizeArtistTitle splits piped title into artist and title`() {
        val (artist, title) = SoulseekMatching.normalizeArtistTitle("Whatever", "Wisp | Your Face")
        assertEquals("wisp", SoulseekMatching.cleanForMatch(artist))
        assertEquals("your face", SoulseekMatching.cleanForMatch(title))
    }

    @Test
    fun `normalizeArtistTitle splits dashed title into artist and title`() {
        val (artist, title) = SoulseekMatching.normalizeArtistTitle("Wisp", "Wisp - Your Face")
        assertEquals("wisp", SoulseekMatching.cleanForMatch(artist))
        assertEquals("your face", SoulseekMatching.cleanForMatch(title))
    }

    @Test
    fun `normalizeArtistTitle strips Topic channel suffix and video noise`() {
        val (artist, title) = SoulseekMatching.normalizeArtistTitle(
            "Kavinsky - Topic",
            "Kavinsky - Nightcall (Official Video)",
        )
        assertEquals("Kavinsky", artist)
        assertEquals("Nightcall", title)
    }

    @Test
    fun `normalizeArtistTitle strips bare MV suffix and artist prefix`() {
        val (artist, title) = SoulseekMatching.normalizeArtistTitle("IU", "IU Blueming M/V")
        assertEquals("IU", artist)
        assertEquals("Blueming", title)
    }

    @Test
    fun `normalizeArtistTitle prefers the latin title over a foreign prefix`() {
        val (artist, title) = SoulseekMatching.normalizeArtistTitle("RADWIMPS", "すずめ - Suzume (feat. Toaka)")
        assertEquals("RADWIMPS", artist)
        assertEquals("Suzume (feat. Toaka)", title)
    }

    @Test
    fun `normalizeArtistTitle does not split a hyphen without surrounding spaces`() {
        val (artist, title) = SoulseekMatching.normalizeArtistTitle("Wisp", "hi-fi lover")
        assertEquals("Wisp", artist)
        assertEquals("hi-fi lover", title)
    }

    @Test
    fun `primaryArtist returns first credit of multi-artist strings`() {
        assertEquals("Daft Punk", SoulseekMatching.primaryArtist("Daft Punk & Julian Casablancas"))
        assertEquals("Tiesto", SoulseekMatching.primaryArtist("Tiesto, Ava Max"))
        assertEquals("Skrillex", SoulseekMatching.primaryArtist("Skrillex feat. Sirah"))
        assertEquals(null, SoulseekMatching.primaryArtist("Radiohead"))
    }

    @Test
    fun `cleanForMatch keeps version tags`() {
        assertTrue(SoulseekMatching.cleanForMatch("Song (Acoustic)").contains("acoustic"))
        assertTrue(SoulseekMatching.cleanForMatch("Song (Instrumental)").contains("instrumental"))
    }

    @Test
    fun `cleanForMatch strips production noise and live`() {
        assertFalse(SoulseekMatching.cleanForMatch("Song (Official Video)").contains("official"))
        assertFalse(SoulseekMatching.cleanForMatch("Song (Official Video)").contains("video"))
        assertFalse(SoulseekMatching.cleanForMatch("Song (Live) [4K]").contains("live"))
    }
}

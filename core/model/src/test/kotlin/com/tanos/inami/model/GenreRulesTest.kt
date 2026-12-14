package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenreRulesTest {

    @Test
    fun `spellings of one genre share a name`() {
        assertEquals(listOf("J-Pop", "J-Pop", "J-Pop"), listOf("jpop", "j-pop", "J Pop").map(GenreRules::canonical))
        assertEquals(listOf("Electronic", "Electronic", "Electronic"), listOf("Electro", "electronic", "Electronica").map(GenreRules::canonical))
        assertEquals("Shoegaze", GenreRules.canonical("  Shoegaze "))
    }

    @Test
    fun `tags that are not genres are rejected`() {
        assertNull(GenreRules.canonical("Music"))
        assertNull(GenreRules.canonical("yyyy"))
        assertNull(GenreRules.canonical("Bossa Nooova"))
        assertEquals("Hip-Hop", GenreRules.canonical("hip hop"))
        assertEquals("Grunge", GenreRules.canonical("Grunge"))
    }

    @Test
    fun storeTranslationsMergeIntoOneGenre() {
        val alternative = listOf("alternative", "Alternative & Indie", "Alternative en Indie", "Alternativo", "Alternatif et Indé")
        assertEquals(List(alternative.size) { "Alternative" }, alternative.map(GenreRules::canonical))
        assertEquals("Electronic", GenreRules.canonical("Électronique"))
        assertEquals("Asian Music", GenreRules.canonical("Aziatische Muziek"))
        val soundtrack = listOf("Film Scores", "Films", "Score", "Stage & Screen", "soundtrack")
        assertEquals(List(soundtrack.size) { "Soundtrack" }, soundtrack.map(GenreRules::canonical))
        assertEquals(listOf("Video Game Music", "Video Game Music"), listOf("Games", "video game music").map(GenreRules::canonical))
        assertEquals("Alternative Rock", GenreRules.canonical("Alternative Rock"))
        assertEquals("ジャズ", GenreRules.canonical("ジャズ"))
    }

    @Test
    fun brokenAndNonGenreTagsAreRejected() {
        assertNull(GenreRules.canonical("eak It Off\u001a\" \u0010�y� T\u0004H5"))
        assertNull(GenreRules.canonical("Rock\u0000"))
        assertNull(GenreRules.canonical("90s"))
        assertNull(GenreRules.canonical("People & Blogs"))
        assertNull(GenreRules.canonical("x".repeat(3) + " a very long sentence that is clearly not any genre name at all"))
        assertEquals("80s Pop", GenreRules.canonical("80s Pop"))
        assertEquals("EDM", GenreRules.canonical("edm"))
    }

    @Test
    fun `genres naming a library artist are caught, broad genre words are not`() {
        val artists = listOf("daft punk", "metal", "ajr").map(GenreRules::words)

        assertTrue(GenreRules.namesArtist("Daft Punk", artists))
        assertTrue(GenreRules.namesArtist("daft punk tracks", artists))
        assertFalse(GenreRules.namesArtist("Metal", artists))
        assertFalse(GenreRules.namesArtist("Punk", artists))
        assertFalse(GenreRules.namesArtist("Ajrock", artists))
    }
}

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
    fun `genres naming a library artist are caught, broad genre words are not`() {
        val artists = listOf("daft punk", "metal", "ajr").map(GenreRules::words)

        assertTrue(GenreRules.namesArtist("Daft Punk", artists))
        assertTrue(GenreRules.namesArtist("daft punk tracks", artists))
        assertFalse(GenreRules.namesArtist("Metal", artists))
        assertFalse(GenreRules.namesArtist("Punk", artists))
        assertFalse(GenreRules.namesArtist("Ajrock", artists))
    }
}

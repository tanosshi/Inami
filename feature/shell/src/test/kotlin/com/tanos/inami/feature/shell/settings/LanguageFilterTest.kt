package com.tanos.inami.feature.shell.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageFilterTest {

    @Test
    fun `blank query returns everything`() {
        assertEquals(TRANSLATION_LANGUAGES, filterLanguages(""))
        assertEquals(TRANSLATION_LANGUAGES, filterLanguages("   "))
    }

    @Test
    fun `prefix search finds japanese`() {
        val results = filterLanguages("jap")
        assertEquals("Japanese", results.first().name)
    }

    @Test
    fun `code prefix matches too`() {
        val results = filterLanguages("ja")
        assertTrue(results.any { it.code == "ja" })
    }

    @Test
    fun `search is case-insensitive`() {
        assertEquals(filterLanguages("GERMAN"), filterLanguages("german"))
        assertEquals("German", filterLanguages("GERMAN").first().name)
    }

    @Test
    fun `prefix matches rank before contains matches`() {
        // "ma" prefixes Malay but only appears inside German/Romanian/etc.
        val results = filterLanguages("ma")
        assertEquals("Malay", results.first().name)
        assertTrue(results.any { it.name == "German" })
    }

    @Test
    fun `contains matches are included`() {
        val results = filterLanguages("nese")
        val names = results.map { it.name }
        assertTrue("Japanese" in names)
        assertTrue("Chinese" in names)
    }

    @Test
    fun `no match yields empty list`() {
        assertEquals(emptyList<TranslationLanguage>(), filterLanguages("zzzz"))
    }

    @Test
    fun `whitespace around the query is ignored`() {
        assertEquals(filterLanguages("japanese"), filterLanguages("  japanese  "))
    }
}

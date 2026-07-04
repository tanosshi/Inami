package com.tanos.inami.feature.shell.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationLanguagesTest {

    @Test
    fun `codes are unique`() {
        val codes = TRANSLATION_LANGUAGES.map { it.code }
        assertEquals(codes.distinct(), codes)
    }

    @Test
    fun `names are unique and non-blank`() {
        val names = TRANSLATION_LANGUAGES.map { it.name }
        assertEquals(names.distinct(), names)
        assertTrue(names.none { it.isBlank() })
    }

    @Test
    fun `codes are lowercase iso-639-1 style`() {
        assertTrue(TRANSLATION_LANGUAGES.all { it.code.length in 2..3 })
        assertTrue(TRANSLATION_LANGUAGES.all { it.code == it.code.lowercase() })
    }

    @Test
    fun `list covers the majors`() {
        val codes = TRANSLATION_LANGUAGES.map { it.code }.toSet()
        assertTrue(setOf("en", "ja", "ko", "zh", "es", "fr", "de", "ru", "ar", "hi").all { it in codes })
    }

    @Test
    fun `display name resolves known codes offline`() {
        assertEquals("Japanese", languageDisplayName("ja"))
        assertEquals("English", languageDisplayName("en"))
        assertEquals("Japanese", languageDisplayName("JA"))
    }

    @Test
    fun `display name of blank defaults to english`() {
        assertEquals("English", languageDisplayName(""))
    }

    @Test
    fun `display name of an unknown code falls back to uppercase code`() {
        assertEquals("XX", languageDisplayName("xx"))
    }
}

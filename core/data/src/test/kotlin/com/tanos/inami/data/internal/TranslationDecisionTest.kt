package com.tanos.inami.data.internal

import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.TranslationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationDecisionTest {

    private val synced = Lyrics.Synced(listOf(LyricLine(0L, "こんにちは")))
    private val providers = listOf(TranslationProvider.GOOGLE_GTX)

    @Test
    fun `explicit preference wins over device language`() {
        assertEquals("de", resolveTargetLanguage("de", "en"))
    }

    @Test
    fun `blank preference follows the device`() {
        assertEquals("ja", resolveTargetLanguage("", "ja"))
    }

    @Test
    fun `blank preference and device fall back to english`() {
        assertEquals("en", resolveTargetLanguage("", ""))
    }

    @Test
    fun `target language is normalized to lowercase`() {
        assertEquals("ja", resolveTargetLanguage("JA", "en"))
    }

    @Test
    fun `auto translate fires for foreign synced lyrics`() {
        assertTrue(shouldAutoTranslate(synced, "ja", "en", null, providers))
    }

    @Test
    fun `auto translate fires for plain lyrics too`() {
        assertTrue(shouldAutoTranslate(Lyrics.Plain("こんにちは"), "ja", "en", null, providers))
    }

    @Test
    fun `no auto translate for instrumental or none`() {
        assertFalse(shouldAutoTranslate(Lyrics.Instrumental, "ja", "en", null, providers))
        assertFalse(shouldAutoTranslate(Lyrics.None, "ja", "en", null, providers))
    }

    @Test
    fun `no auto translate without providers`() {
        assertFalse(shouldAutoTranslate(synced, "ja", "en", null, emptyList()))
    }

    @Test
    fun `no auto translate when lyrics already match the target`() {
        assertFalse(shouldAutoTranslate(synced, "en", "en", null, providers))
    }

    @Test
    fun `undetected language still allows auto translate`() {
        // Latin/undetected scripts keep sl=auto viable — the provider decides.
        assertTrue(shouldAutoTranslate(Lyrics.Plain("hello world"), null, "de", null, providers))
    }

    @Test
    fun `cached translation in the target language suppresses refetch`() {
        assertFalse(shouldAutoTranslate(synced, "ja", "en", "en", providers))
    }

    @Test
    fun `cached translation in another language re-translates`() {
        assertTrue(shouldAutoTranslate(synced, "ja", "en", "de", providers))
    }
}

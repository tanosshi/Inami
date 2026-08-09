package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationProviderTest {

    @Test
    fun `default order matches the spec priority`() {
        assertEquals(
            listOf(
                TranslationProvider.GOOGLE_GTX,
                TranslationProvider.GOOGLE_CLIENTS5,
                TranslationProvider.MOZHI,
                TranslationProvider.MYMEMORY,
                TranslationProvider.MUSIXMATCH,
            ),
            TranslationProvider.DEFAULT_ORDER,
        )
    }

    @Test
    fun `effective providers filter order to enabled keeping slots`() {
        val order = listOf(
            TranslationProvider.MOZHI,
            TranslationProvider.GOOGLE_GTX,
            TranslationProvider.MUSIXMATCH,
            TranslationProvider.GOOGLE_CLIENTS5,
            TranslationProvider.MYMEMORY,
        )
        val enabled = setOf(TranslationProvider.GOOGLE_GTX, TranslationProvider.MUSIXMATCH)
        assertEquals(
            listOf(TranslationProvider.GOOGLE_GTX, TranslationProvider.MUSIXMATCH),
            effectiveTranslationProviders(order, enabled),
        )
    }

    @Test
    fun `effective providers empty when nothing enabled`() {
        assertEquals(
            emptyList<TranslationProvider>(),
            effectiveTranslationProviders(TranslationProvider.DEFAULT_ORDER, emptySet()),
        )
    }

    @Test
    fun `repair appends providers missing from a stored order`() {
        val stored = listOf(TranslationProvider.MYMEMORY, TranslationProvider.GOOGLE_GTX)
        assertEquals(
            listOf(
                TranslationProvider.MYMEMORY,
                TranslationProvider.GOOGLE_GTX,
                TranslationProvider.GOOGLE_CLIENTS5,
                TranslationProvider.MOZHI,
                TranslationProvider.MUSIXMATCH,
            ),
            repairedTranslationOrder(stored),
        )
    }

    @Test
    fun `repair dedupes corrupt duplicates`() {
        val stored = listOf(
            TranslationProvider.MOZHI,
            TranslationProvider.MOZHI,
            TranslationProvider.GOOGLE_GTX,
        )
        val repaired = repairedTranslationOrder(stored)
        assertEquals(TranslationProvider.entries.size, repaired.size)
        assertEquals(repaired.distinct(), repaired)
        assertEquals(TranslationProvider.MOZHI, repaired.first())
    }

    @Test
    fun `active providers use only the first engine when requested`() {
        val settings = AppSettings(
            translationProvidersEnabled = TranslationProvider.entries.toSet(),
            networking = NetworkingSettings(singleTranslationEngine = true),
        )

        assertEquals(
            listOf(TranslationProvider.GOOGLE_GTX),
            settings.activeTranslationProviders(),
        )
    }

    @Test
    fun `active providers are empty when translations or networking are disabled`() {
        val translationsDisabled = AppSettings(
            networking = NetworkingSettings(translationsEnabled = false),
        )
        val offline = AppSettings(
            networking = NetworkingSettings(offlineMode = true),
        )

        assertEquals(emptyList<TranslationProvider>(), translationsDisabled.activeTranslationProviders())
        assertEquals(emptyList<TranslationProvider>(), offline.activeTranslationProviders())
    }

    @Test
    fun `repair of full order is identity`() {
        assertEquals(
            TranslationProvider.DEFAULT_ORDER,
            repairedTranslationOrder(TranslationProvider.DEFAULT_ORDER),
        )
    }
}

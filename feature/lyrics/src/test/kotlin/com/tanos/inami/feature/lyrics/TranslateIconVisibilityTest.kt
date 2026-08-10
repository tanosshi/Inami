package com.tanos.inami.feature.lyrics

import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslateIconVisibilityTest {

    private val synced = Lyrics.Synced(listOf(LyricLine(0L, "こんにちは")))

    @Test
    fun `visible for foreign synced lyrics with providers`() {
        assertTrue(
            translateIconVisible(
                showIconSetting = true,
                hasProviders = true,
                lyrics = synced,
                detectedLang = "ja",
                targetLang = "en",
                hasTranslation = false,
            ),
        )
    }

    @Test
    fun `hidden when the setting is off`() {
        assertFalse(
            translateIconVisible(
                showIconSetting = false,
                hasProviders = true,
                lyrics = synced,
                detectedLang = "ja",
                targetLang = "en",
                hasTranslation = false,
            ),
        )
    }

    @Test
    fun `hidden without any enabled providers`() {
        assertFalse(
            translateIconVisible(
                showIconSetting = true,
                hasProviders = false,
                lyrics = synced,
                detectedLang = "ja",
                targetLang = "en",
                hasTranslation = false,
            ),
        )
    }

    @Test
    fun `hidden for instrumental and missing lyrics`() {
        listOf(Lyrics.Instrumental, Lyrics.None).forEach { lyrics ->
            assertFalse(
                translateIconVisible(
                    showIconSetting = true,
                    hasProviders = true,
                    lyrics = lyrics,
                    detectedLang = null,
                    targetLang = "en",
                    hasTranslation = false,
                ),
            )
        }
    }

    @Test
    fun `hidden when lyrics already match the target and nothing is cached`() {
        assertFalse(
            translateIconVisible(
                showIconSetting = true,
                hasProviders = true,
                lyrics = synced,
                detectedLang = "en",
                targetLang = "en",
                hasTranslation = false,
            ),
        )
    }

    @Test
    fun `visible for a usable cached translation when providers are disabled`() {
        assertTrue(
            translateIconVisible(
                showIconSetting = true,
                hasProviders = false,
                lyrics = synced,
                detectedLang = "en",
                targetLang = "en",
                hasTranslation = true,
            ),
        )
    }

    @Test
    fun `faulty cached translations stay hidden without providers`() {
        val faultyTranslations = listOf(
            Lyrics.None,
            Lyrics.Instrumental,
            Lyrics.Plain("   "),
            Lyrics.Synced(emptyList()),
            Lyrics.Synced(listOf(LyricLine(0L, "   "))),
        )

        faultyTranslations.forEach { assertFalse(cachedTranslationUsable(it)) }
        assertFalse(
            translateIconVisible(
                showIconSetting = true,
                hasProviders = false,
                lyrics = synced,
                detectedLang = "ja",
                targetLang = "en",
                hasTranslation = cachedTranslationUsable(Lyrics.None),
            ),
        )
    }

    @Test
    fun `undetected language keeps the icon for plain lyrics`() {
        // English-looking lyrics with an English target hide the icon (heuristic), so an
        // undetected script only keeps it when the target is another language.
        assertTrue(
            translateIconVisible(
                showIconSetting = true,
                hasProviders = true,
                lyrics = Lyrics.Plain("hello there"),
                detectedLang = null,
                targetLang = "de",
                hasTranslation = false,
            ),
        )
    }

    @Test
    fun `lyricsLanguageOf reads synced lines and plain text`() {
        assertEquals("ja", lyricsLanguageOf(synced))
        assertEquals("ko", lyricsLanguageOf(Lyrics.Plain("사랑해요 그대여")))
        assertNull(lyricsLanguageOf(Lyrics.Instrumental))
        assertNull(lyricsLanguageOf(Lyrics.None))
    }
}

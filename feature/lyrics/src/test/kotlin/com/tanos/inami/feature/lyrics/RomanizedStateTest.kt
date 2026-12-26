package com.tanos.inami.feature.lyrics

import com.tanos.inami.data.RomanizedLyrics
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.LyricsRomanization
import com.tanos.inami.model.ReadingsAccess
import com.tanos.inami.model.TranslatedLyricsPlace
import com.tanos.inami.model.WordTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RomanizedStateTest {
    private val lyrics = Lyrics.Synced(listOf(LyricLine(0L, "君の声", listOf(WordTiming(0, 100, "君の"), WordTiming(100, 400, "声"))), LyricLine(500L, "Hey")))
    private val translation = Lyrics.Synced(listOf(LyricLine(0L, "Your voice"), LyricLine(500L, "Hey")))
    private val letters = RomanizedLyrics(listOf("Kimi no koe", "Hey"), provider = "Google Translate")
    private val above = LyricsUiState(lyrics = lyrics, romanized = letters, romanization = LyricsRomanization.ABOVE)

    @Test
    fun lettersSitBetweenTranslationAndLine() {
        assertEquals(listOf("Kimi no koe"), above.notes!![0])
        assertFalse(above.translationAbove)
        val both = above.copy(translated = translation, showTranslated = true, translatedLyricsPlace = TranslatedLyricsPlace.ABOVE)
        assertEquals(listOf("Your voice", "Kimi no koe"), both.notes!![0])
        assertEquals(emptyList<String>(), both.notes!![1])
        assertTrue(both.translationAbove)
    }

    @Test
    fun replacedLettersKeepTheTimingAndYieldToATranslation() {
        val replaced = above.copy(romanization = LyricsRomanization.REPLACE)
        val line = (replaced.displayedLyrics as Lyrics.Synced).lines[0]
        assertEquals("Kimi no koe", line.text)
        assertEquals(line.text, line.words.joinToString("") { it.text })
        assertEquals(0L, line.words.first().startMs)
        assertEquals(400L, line.words.last().endMs)
        assertTrue(line.words.zipWithNext().all { (a, b) -> a.endMs == b.startMs })
        assertNull(replaced.notes)
        assertEquals(translation, replaced.copy(translated = translation, showTranslated = true).displayedLyrics)
    }

    @Test
    fun wordsMatchOneForOneWhenTheyCan() {
        val line = LyricLine(0L, "너를 사랑해", listOf(WordTiming(0, 300, "너를 "), WordTiming(350, 900, "사랑해"))).withText("Neoreul saranghae")
        assertEquals(listOf(0L to 300L, 350L to 900L), line.words.map { it.startMs to it.endMs })
        assertEquals("Neoreul saranghae", line.words.joinToString("") { it.text })
    }

    @Test
    fun theCreditSaysWhoReadThemOrWhatIsMissing() {
        assertEquals("Latin letters by Google Translate", above.credit.toString())
        val missing = above.copy(romanized = letters.copy(provider = null, missingBecause = ReadingsAccess.GOOGLE_OFF))
        assertEquals("Latin letters need Google Translate, which is off", missing.credit.toString())
    }

    @Test
    fun oneProviderForBothIsNamedOnce() {
        val both = above.copy(
            translated = translation,
            showTranslated = true,
            translatedLyricsPlace = TranslatedLyricsPlace.ABOVE,
            translationProvider = "Google Translate",
        )
        assertEquals("Full translation by Google Translate", both.credit.toString())
        assertEquals("Translation by Mozhi · Latin letters by Google Translate", both.copy(translationProvider = "Mozhi").credit.toString())
        val partly = both.copy(romanized = letters.copy(missingBecause = ReadingsAccess.OPEN))
        assertEquals("Translation by Google Translate · Some Latin letters couldn't be loaded", partly.credit.toString())
    }
}

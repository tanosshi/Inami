package com.tanos.inami.data.internal

import com.tanos.inami.data.internal.LyricsSearchUtils.MatchQuality
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsSearchUtilsTest {

    private fun matches(text: String, query: String) = LyricsSearchUtils.findMatchingLines(Lyrics.Plain(text), query)

    @Test
    fun `queryTerms keeps order and strips punctuation`() {
        assertEquals(listOf("hello", "world"), LyricsSearchUtils.queryTerms("Hello, world!"))
        assertEquals(listOf("don't", "stop"), LyricsSearchUtils.queryTerms("Don\u2019t stop"))
    }

    @Test
    fun `tokenizeLine keeps non latin words and deduplicates`() {
        assertEquals(listOf("love"), LyricsSearchUtils.tokenizeLine("love love love"))
        assertEquals(listOf("привет", "мир"), LyricsSearchUtils.tokenizeLine("Привет, мир"))
    }

    @Test
    fun `whole words and a typed prefix on the last word match`() {
        val text = "I want to hold your hand\nNothing else matters"
        assertTrue(matches(text, "hold your").isNotEmpty())
        assertTrue(matches(text, "hold you").isNotEmpty())
        assertTrue(matches(text, "matte").isNotEmpty())
    }

    @Test
    fun `earlier words never match as prefixes`() {
        assertTrue(matches("Holding your hand", "hold your").isEmpty())
    }

    @Test
    fun `short words need an exact match`() {
        assertTrue(matches("Look at the stars", "lo").isEmpty())
        assertTrue(matches("Tho it hurts", "the").isEmpty())
    }

    @Test
    fun `short words get no typo tolerance`() {
        assertTrue(matches("I could live forever", "love").isEmpty())
    }

    @Test
    fun `long words tolerate one typo`() {
        assertTrue(matches("Nothing else matters tonight", "mattrs").isNotEmpty())
        assertTrue(matches("Nothing else matters tonight", "mattxyz").isEmpty())
    }

    @Test
    fun `every word must be on the line`() {
        assertTrue(matches("Yellow submarine", "quantum physics").isEmpty())
        assertTrue(matches("Hello there\nWorld again", "hello again").isEmpty())
    }

    @Test
    fun `substrings inside words do not match`() {
        assertTrue(matches("A glove on the floor", "love").isEmpty())
    }

    @Test
    fun `phrase ranks above scattered words`() {
        val ranked = LyricsSearchUtils.rankLines(
            listOf("your hand I hold", "hold your hand"),
            LyricsSearchUtils.queryTerms("hold your hand"),
        )
        assertEquals("hold your hand", ranked.first().line)
        assertEquals(MatchQuality.PHRASE, ranked.first().quality)
        assertEquals(MatchQuality.ALL_WORDS, ranked.last().quality)
    }

    @Test
    fun `phrase wrapping onto the next line still matches`() {
        val ranked = LyricsSearchUtils.rankLines(
            listOf("I just called to say", "I love you"),
            LyricsSearchUtils.queryTerms("to say i love"),
        )
        assertEquals("I just called to say", ranked.single().line)
        assertEquals(MatchQuality.PHRASE, ranked.single().quality)
    }

    @Test
    fun `blank synced lines are ignored`() {
        val lyrics = Lyrics.Synced(lines = listOf(LyricLine(0L, "Find me"), LyricLine(1_000L, "   ")))
        val found = LyricsSearchUtils.findMatchingLines(lyrics, "find")
        assertEquals(1, found.size)
        assertFalse(found.any { it.isBlank() })
    }
}

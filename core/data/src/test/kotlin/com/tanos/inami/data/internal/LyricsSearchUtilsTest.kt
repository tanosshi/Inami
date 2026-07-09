package com.tanos.inami.data.internal

import com.tanos.inami.database.LyricsSearchIndexEntity
import com.tanos.inami.model.Lyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsSearchUtilsTest {

    @Test
    fun `tokenizeQuery strips punctuation and short tokens`() {
        assertEquals(listOf("hello", "world"), LyricsSearchUtils.tokenizeQuery("Hello, world!"))
        assertEquals(listOf("love", "song"), LyricsSearchUtils.tokenizeQuery("a love song"))
    }

    @Test
    fun `findMatchingLines supports exact and partial matches`() {
        val lyrics = Lyrics.Plain("I want to hold your hand\nNothing else matters")
        assertTrue(LyricsSearchUtils.findMatchingLines(lyrics, "hold your").isNotEmpty())
        assertTrue(LyricsSearchUtils.findMatchingLines(lyrics, "hold").isNotEmpty())
    }

    @Test
    fun `findMatchingLines tolerates typos for longer queries`() {
        val lyrics = Lyrics.Plain("Nothing else matters tonight")
        assertTrue(LyricsSearchUtils.findMatchingLines(lyrics, "matter").isNotEmpty())
        assertTrue(LyricsSearchUtils.findMatchingLines(lyrics, "mattter").isNotEmpty())
    }

    @Test
    fun `findMatchingLines returns empty for unrelated queries`() {
        val lyrics = Lyrics.Plain("Yellow submarine")
        assertTrue(LyricsSearchUtils.findMatchingLines(lyrics, "quantum physics").isEmpty())
    }

    @Test
    fun `findMatchingLines does not match unrelated substrings`() {
        val lyrics = Lyrics.Plain("A glove on the floor")
        assertTrue(LyricsSearchUtils.findMatchingLines(lyrics, "love").isEmpty())
    }

    @Test
    fun `tokenizeLine deduplicates repeated words`() {
        assertEquals(listOf("love"), LyricsSearchUtils.tokenizeLine("love love love"))
    }

    @Test
    fun `collectIndexedLineMatches requires every query word on the same line`() {
        val entries = listOf(
            LyricsSearchIndexEntity(word = "hello", songId = 1, lineNumber = 0, lineText = "hello world"),
            LyricsSearchIndexEntity(word = "world", songId = 1, lineNumber = 0, lineText = "hello world"),
            LyricsSearchIndexEntity(word = "hello", songId = 1, lineNumber = 1, lineText = "hello there"),
            LyricsSearchIndexEntity(word = "world", songId = 1, lineNumber = 2, lineText = "world again"),
        )

        assertEquals(listOf("hello world"), LyricsSearchUtils.collectIndexedLineMatches(entries, listOf("hello", "world")))
        assertTrue(LyricsSearchUtils.collectIndexedLineMatches(entries, listOf("hello", "again")).isEmpty())
    }

    @Test
    fun `findMatchingLines ignores blank synced lines`() {
        val lyrics = Lyrics.Synced(
                lines = listOf(
                    com.tanos.inami.model.LyricLine(0L, "Find me"),
                    com.tanos.inami.model.LyricLine(1_000L, "   "),
                ),
        )
        val matches = LyricsSearchUtils.findMatchingLines(lyrics, "find")
        assertEquals(1, matches.size)
        assertFalse(matches.any { it.isBlank() })
    }
}

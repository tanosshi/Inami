package com.tanos.inami.data.metadata

import com.tanos.inami.model.Lyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimpleLrcParserTest {

    @Test
    fun `null or blank input maps to None`() {
        assertTrue(SimpleLrcParser.parse(null) is Lyrics.None)
        assertTrue(SimpleLrcParser.parse("   ") is Lyrics.None)
    }

    @Test
    fun `literal instrumental maps to Instrumental`() {
        assertTrue(SimpleLrcParser.parse("instrumental") is Lyrics.Instrumental)
        assertTrue(SimpleLrcParser.parse("  Instrumental  ") is Lyrics.Instrumental)
    }

    @Test
    fun `synced lyrics parse timestamps to milliseconds and sort`() {
        val raw = """
            [00:12.50]Second line
            [00:01.00]First line
            [01:00.123]Third line
        """.trimIndent()

        val lyrics = SimpleLrcParser.parse(raw)
        assertTrue(lyrics is Lyrics.Synced)
        val lines = (lyrics as Lyrics.Synced).lines

        assertEquals(3, lines.size)
        assertEquals(1_000L, lines[0].startMs)
        assertEquals("First line", lines[0].text)
        assertEquals(12_500L, lines[1].startMs)
        assertEquals("Second line", lines[1].text)
        assertEquals(60_123L, lines[2].startMs)
    }

    @Test
    fun `two-digit fraction is normalized to milliseconds`() {
        val lyrics = SimpleLrcParser.parse("[00:00.05]hi") as Lyrics.Synced
        assertEquals(50L, lyrics.lines.single().startMs)
    }

    @Test
    fun `text without timestamps falls back to Plain`() {
        val raw = "Just some\nplain words"
        val lyrics = SimpleLrcParser.parse(raw)
        assertTrue(lyrics is Lyrics.Plain)
        assertEquals(raw, (lyrics as Lyrics.Plain).text)
    }

    @Test
    fun `blank lyric lines are dropped`() {
        val raw = "[00:01.00]\n[00:02.00]real line"
        val lines = (SimpleLrcParser.parse(raw) as Lyrics.Synced).lines
        assertEquals(1, lines.size)
        assertEquals("real line", lines.single().text)
    }

    @Test
    fun `duplicate timestamps keep the original lyric instead of the translation`() {
        val raw = """
            [00:01.00]Original first line
            [00:02.00]Original second line
            [00:01.00]Translated first line
            [00:02.00]Translated second line
        """.trimIndent()

        val lines = (SimpleLrcParser.parse(raw) as Lyrics.Synced).lines

        assertEquals(2, lines.size)
        assertEquals("Original first line", lines[0].text)
        assertEquals("Original second line", lines[1].text)
    }
}

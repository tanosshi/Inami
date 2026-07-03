package com.tanos.inami.data.internal

import com.tanos.inami.model.Lyrics
import org.junit.Assert.assertEquals
import org.junit.Test

class LrcParserTest {

    @Test
    fun `au instrumental marker and null text count as no lyrics`() {
        assertEquals(Lyrics.Instrumental, LrcParser.parse("[au: instrumental]"))
        assertEquals(Lyrics.Instrumental, LrcParser.parse("[instrumental:true]"))
        assertEquals(Lyrics.None, LrcParser.parse("null"))
        assertEquals(Lyrics.None, LrcParser.parse(null))
    }

    @Test
    fun `processing drops credit and section lines from synced lyrics`() {
        val raw = """
            [00:01.00]作词：someone
            [00:02.00][Intro]
            [00:03.00]real lyric line
        """.trimIndent()
        val parsed = LrcParser.parse(raw) as Lyrics.Synced
        assertEquals(listOf("real lyric line"), parsed.lines.map { it.text })
    }

    @Test
    fun `processing disabled keeps every line`() {
        val raw = "作词：someone\nreal line"
        val parsed = LrcParser.parse(raw, process = false) as Lyrics.Plain
        assertEquals(raw, parsed.text)
    }

    @Test
    fun `duplicate timestamps keep the first lyric`() {
        val lyrics = LrcParser.parse(
            """
            [00:01.00]english
            [00:01.00]chinese
            """.trimIndent(),
        ) as Lyrics.Synced

        assertEquals(1, lyrics.lines.size)
        assertEquals("english", lyrics.lines.single().text)
    }
}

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

    @Test
    fun `processing drops produce composed and lyrics credit lines`() {
        val raw = """
            [00:01.00]Produced by someone
            [00:02.00]Composed by someone else
            [00:03.00]Lyrics by a writer
            [00:04.00]작사 : 누군가
            [00:05.00]real lyric line
        """.trimIndent()
        val parsed = LrcParser.parse(raw) as Lyrics.Synced
        assertEquals(listOf("real lyric line"), parsed.lines.map { it.text })
    }

    @Test
    fun `processing drops a title banner on the first line`() {
        val synced = LrcParser.parse(
            "[00:01.00]IU - Love wins all\n[00:05.00]first sung line",
            title = "Love wins all",
            artist = "IU",
        ) as Lyrics.Synced
        assertEquals(listOf("first sung line"), synced.lines.map { it.text })

        val plain = LrcParser.parse("Love wins all (Lyrics)\nfirst sung line", title = "Love wins all") as Lyrics.Plain
        assertEquals("first sung line", plain.text)
    }

    @Test
    fun `first line that sings the title is kept`() {
        val raw = "[00:01.00]Hello, it's me\n[00:05.00]I was wondering"
        val parsed = LrcParser.parse(raw, title = "Hello", artist = "Adele") as Lyrics.Synced
        assertEquals(listOf("Hello, it's me", "I was wondering"), parsed.lines.map { it.text })
    }
}

package com.tanos.inami.data.internal

import com.tanos.inami.common.TtmlLyrics
import com.tanos.inami.model.LyricsAttribution
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.WordTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    fun `provider stand-ins for instrumentals are instrumental with or without processing`() {
        val netEase = "{\"t\":0,\"c\":[{\"tx\":\"作曲: \"},{\"tx\":\"Shamar Henderson\"}]}\n" +
            "[00:01.00]作词: Shamar Henderson\n[00:05.00]纯音乐，请欣赏\n"
        assertEquals(Lyrics.Instrumental, LrcParser.parse(netEase))
        assertEquals(Lyrics.Instrumental, LrcParser.parse(netEase, process = false))
        assertEquals(Lyrics.Instrumental, LrcParser.parse("纯音乐,请欣赏"))
        assertEquals(Lyrics.Instrumental, LrcParser.parse("[00:00.00]此歌曲为没有填词的纯音乐，请您欣赏"))
    }

    @Test
    fun `a stand-in inside real lyrics stays a lyric line`() {
        val parsed = LrcParser.parse("[00:01.00]纯音乐，请欣赏\n[00:04.00]then the words begin")
        assertTrue(parsed is Lyrics.Synced)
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

    @Test
    fun `enhanced lrc yields clean text and words whose text rebuilds the line`() {
        val raw = "[00:01.00]<00:01.00>Is <00:01.46>this <00:01.81>the <00:02.22>real life? <00:02.91>\n" +
            "[00:03.73]<00:03.73>Caught <00:04.14>in"

        val parsed = LrcParser.parse(raw, wordTiming = true) as Lyrics.Synced

        val first = parsed.lines.first()
        assertEquals("Is this the real life?", first.text)
        assertEquals(first.text, first.words.joinToString("") { it.text })
        assertEquals(
            listOf(
                WordTiming(1_000L, 1_460L, "Is "),
                WordTiming(1_460L, 1_810L, "this "),
                WordTiming(1_810L, 2_220L, "the "),
                WordTiming(2_220L, 2_910L, "real life?"),
            ),
            first.words,
        )
        val last = parsed.lines.last()
        assertEquals("Caught in", last.text)
        assertEquals(4_140L + 1_500L, last.words.last().endMs)
    }

    @Test
    fun `open last word closes at the next line`() {
        val raw = "[00:01.00]<00:01.00>Hold <00:01.50>on\n[00:02.00]<00:02.00>Next"

        val parsed = LrcParser.parse(raw, wordTiming = true) as Lyrics.Synced

        assertEquals(2_000L, parsed.lines.first().words.last().endMs)
    }

    @Test
    fun `word timing off keeps clean lines without words`() {
        val raw = "[00:01.00]<00:01.00>Hey <00:01.40>there<00:02.00>"

        val parsed = LrcParser.parse(raw) as Lyrics.Synced

        assertEquals("Hey there", parsed.lines.single().text)
        assertTrue(parsed.lines.single().words.isEmpty())
    }

    @Test
    fun `repeated line stamps shift their words`() {
        val raw = "[00:10.00][00:50.00]<00:10.00>La <00:10.50>la<00:11.00>"

        val parsed = LrcParser.parse(raw, wordTiming = true) as Lyrics.Synced

        assertEquals(listOf(10_000L, 50_000L), parsed.lines.map { it.startMs })
        assertEquals(50_500L, parsed.lines.last().words[1].startMs)
        assertEquals(51_000L, parsed.lines.last().words[1].endMs)
    }

    @Test
    fun `out of order word stamps are dropped instead of misdrawn`() {
        val raw = "[00:05.00]<00:05.00>one <00:04.00>two"

        val parsed = LrcParser.parse(raw, wordTiming = true) as Lyrics.Synced

        assertEquals("one two", parsed.lines.single().text)
        assertTrue(parsed.lines.single().words.isEmpty())
    }

    @Test
    fun `credit lines with word stamps are still processed away`() {
        val raw = "[00:00.50]<00:00.50>Lyrics <00:00.80>by：Someone\n[00:02.00]<00:02.00>Real <00:02.40>line"

        val parsed = LrcParser.parse(raw, wordTiming = true) as Lyrics.Synced

        assertEquals(listOf("Real line"), parsed.lines.map { it.text })
    }

    @Test
    fun `processing drops written-by credits but keeps lyrics that start with written`() {
        val raw = """
            [00:01.00]Written by Someone & Another
            [00:02.00]Songwriters: Someone
            [00:03.00]Music by a composer
            [00:04.00]Written in the stars
        """.trimIndent()

        val parsed = LrcParser.parse(raw) as Lyrics.Synced

        assertEquals(listOf("Written in the stars"), parsed.lines.map { it.text })
    }

    @Test
    fun `ttml word timing survives conversion and is never replaced by estimates`() {
        val ttml = """<tt><body><p begin="1.0" end="3.0"><span begin="1.0" end="1.5">hey</span> <span begin="2.0" end="3.0">you</span></p><p begin="4.0" end="6.0">plain line here</p></body></tt>"""
        val raw = TtmlLyrics.toEnhancedLrc(ttml)?.lyrics

        val parsed = LrcParser.parse(raw, wordTiming = true, predictWords = true) as Lyrics.Synced

        assertEquals(listOf(1_000L, 2_000L), parsed.lines[0].words.map(WordTiming::startMs))
        assertEquals(false, parsed.lines[0].wordsEstimated)
        assertEquals(true, parsed.lines[1].wordsEstimated)
    }

    @Test
    fun `the credit a source asks for is read from the lyrics and never shown as a line`() {
        val attribution = requireNotNull(LyricsAttribution.unison("9qnqYL0eNNI", "A Dumpling", "a0056c"))

        assertEquals(
            Lyrics.Synced(listOf(LyricLine(1_000L, "Look at the stars")), attribution),
            LrcParser.parse(attribution.attachTo("[00:01.00]Look at the stars")),
        )
        listOf(true, false).forEach { process ->
            assertEquals(Lyrics.Plain("Look at the stars", attribution), LrcParser.parse(attribution.attachTo("Look at the stars"), process))
        }
    }

    @Test
    fun `a file can't bring its own links`() {
        val parsed = LrcParser.parse("[re:Unison https://example.com/song/a]\n[by:me https://example.com]\n[00:01.00]words")

        assertEquals(null, parsed.attribution)
    }
}

package com.tanos.inami.provider.scrapers.fetchers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TtmlLyricsTest {

    @Test
    fun `background vocals follow the lead words and translations are dropped`() {
        val ttml = """
            <tt xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><body dur="3:20.000"><div>
            <p begin="2:21.000" end="2:23.809"><span begin="2:21.000" end="2:21.445">let</span> <span begin="2:21.445" end="2:22.261">go</span>
              <span ttm:role="x-bg"><span begin="2:21.720" end="2:22.154">(let</span> <span begin="2:22.154" end="2:23.809">go)</span></span>
              <span ttm:role="x-translation" xml:lang="fr">laisse partir</span></p>
            </div></body></tt>
        """.trimIndent()

        val converted = TtmlLyrics.toEnhancedLrc(ttml)

        assertEquals(
            "[02:21.00]<02:21.00>let <02:21.44>go <02:21.72>(let <02:22.15>go)<02:23.80>",
            converted?.lyrics,
        )
        assertEquals(200_000L, converted?.durationMs)
    }

    @Test
    fun `background vocals that start before the lead words end are left out`() {
        val ttml = """
            <tt><body><p begin="1.0" end="3.0"><span begin="1.0" end="1.5">hey</span> <span begin="2.0" end="3.0">you</span><span ttm:role="x-bg" begin="1.2" end="1.6"><span begin="1.2" end="1.6">(ooh)</span></span></p></body></tt>
        """.trimIndent()

        assertEquals("[00:01.00]<00:01.00>hey<00:01.50> <00:02.00>you<00:03.00>", TtmlLyrics.toEnhancedLrc(ttml)?.lyrics)
    }

    @Test
    fun `syllables of one word stay joined`() {
        val ttml = """<tt><body><p begin="00:00:05.000"><span begin="00:00:05.000" end="00:00:05.300">beau</span><span begin="00:00:05.300" end="00:00:05.600">ti</span><span begin="00:00:05.600" end="00:00:06.000">ful</span></p></body></tt>"""

        assertEquals("[00:05.00]<00:05.00>beau<00:05.30>ti<00:05.60>ful<00:06.00>", TtmlLyrics.toEnhancedLrc(ttml)?.lyrics)
    }

    @Test
    fun `line timed ttml becomes plain lrc lines with entities decoded`() {
        val ttml = """
            <tt itunes:timing="Line"><body><div>
            <p begin="12.5s" end="15s">Rock &amp; roll&#39;s alive</p>
            <p begin="1:02.250" end="1:05">Second &quot;line&quot;</p>
            </div></body></tt>
        """.trimIndent()

        assertEquals("[00:12.50]Rock & roll's alive\n[01:02.25]Second \"line\"", TtmlLyrics.toEnhancedLrc(ttml)?.lyrics)
    }

    @Test
    fun `untimed ttml becomes plain text`() {
        val ttml = "<tt><body><div><p>First line</p><p>Second<br/>half</p></div></body></tt>"

        assertEquals("First line\nSecond half", TtmlLyrics.toEnhancedLrc(ttml)?.lyrics)
    }

    @Test
    fun `documents without paragraphs yield nothing`() {
        assertNull(TtmlLyrics.toEnhancedLrc("<tt><body></body></tt>"))
        assertNull(TtmlLyrics.toEnhancedLrc("not xml"))
    }

    @Test
    fun `clock and offset times parse to milliseconds`() {
        assertEquals(33_522L, TtmlLyrics.parseTimeMs("33.522"))
        assertEquals(62_345L, TtmlLyrics.parseTimeMs("1:02.345"))
        assertEquals(3_723_456L, TtmlLyrics.parseTimeMs("01:02:03.456"))
        assertEquals(12_500L, TtmlLyrics.parseTimeMs("12.5s"))
        assertNull(TtmlLyrics.parseTimeMs("soon"))
    }
}

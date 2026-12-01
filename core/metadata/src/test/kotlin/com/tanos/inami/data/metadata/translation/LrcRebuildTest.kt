package com.tanos.inami.data.metadata.translation

import com.tanos.inami.data.metadata.SimpleLrcParser
import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcRebuildTest {

    private val lines = listOf(
        LyricLine(startMs = 0L, text = "こんにちは"),
        LyricLine(startMs = 12_340L, text = "世界"),
        LyricLine(startMs = 83_999L, text = "さようなら"),
    )

    @Test
    fun `rebuilds lrc with original timestamps and translated texts`() {
        val lrc = rebuildLrc(lines, listOf("Hello", "World", "Goodbye"))
        assertEquals(
            "[00:00.000]Hello\n[00:12.340]World\n[01:23.999]Goodbye",
            lrc,
        )
    }

    @Test
    fun `count mismatch returns null`() {
        assertNull(rebuildLrc(lines, listOf("only", "two")))
    }

    @Test
    fun `timestamp formatting pads minutes seconds millis`() {
        assertEquals("00:00.000", formatLrcTimestamp(0L))
        assertEquals("00:05.007", formatLrcTimestamp(5_007L))
        assertEquals("10:59.999", formatLrcTimestamp(659_999L))
    }

    @Test
    fun `negative timestamps clamp to zero`() {
        assertEquals("00:00.000", formatLrcTimestamp(-42L))
    }

    @Test
    fun `rebuilt lrc round-trips through SimpleLrcParser with timings intact`() {
        val lrc = rebuildLrc(lines, listOf("Hello", "World", "Goodbye"))!!
        val parsed = SimpleLrcParser.parse(lrc)
        assertTrue(parsed is Lyrics.Synced)
        val synced = parsed as Lyrics.Synced
        assertEquals(lines.map { it.startMs }, synced.lines.map { it.startMs })
        assertEquals(listOf("Hello", "World", "Goodbye"), synced.lines.map { it.text })
    }
}

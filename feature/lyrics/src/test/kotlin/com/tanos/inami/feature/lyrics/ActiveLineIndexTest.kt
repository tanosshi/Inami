package com.tanos.inami.feature.lyrics

import com.tanos.inami.model.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Test

class ActiveLineIndexTest {

    private val lines = listOf(
        LyricLine(startMs = 0L, text = "first"),
        LyricLine(startMs = 1_000L, text = "second"),
        LyricLine(startMs = 2_500L, text = "third"),
        LyricLine(startMs = 4_000L, text = "fourth"),
    )

    @Test
    fun `before first timestamp clamps to zero`() {
        val late = listOf(LyricLine(startMs = 5_000L, text = "late start"))
        assertEquals(0, activeLineIndex(late, positionMs = 1_000L))
    }

    @Test
    fun `exact timestamp selects that line`() {
        assertEquals(1, activeLineIndex(lines, positionMs = 1_000L))
        assertEquals(2, activeLineIndex(lines, positionMs = 2_500L))
    }

    @Test
    fun `between timestamps selects the earlier line`() {
        assertEquals(1, activeLineIndex(lines, positionMs = 1_999L))
        assertEquals(2, activeLineIndex(lines, positionMs = 3_999L))
    }

    @Test
    fun `past the last timestamp stays on the last line`() {
        assertEquals(3, activeLineIndex(lines, positionMs = 60_000L))
    }

    @Test
    fun `empty lines clamps to zero`() {
        assertEquals(0, activeLineIndex(emptyList(), positionMs = 1_234L))
    }
}

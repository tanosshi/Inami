package com.tanos.inami.feature.lyrics.overlay

import androidx.compose.ui.graphics.Color
import com.tanos.inami.model.FLOATING_LYRICS_MIDDLE
import com.tanos.inami.model.FloatingLyricsLayout
import com.tanos.inami.model.FloatingLyricsOtherLines
import com.tanos.inami.model.FloatingLyricsSettings
import com.tanos.inami.model.FloatingLyricsSide
import com.tanos.inami.model.FloatingLyricsTranslation
import com.tanos.inami.model.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FloatingLyricsPresentationTest {
    private val lyrics = List(6) { LyricLine(it * 1_000L + 1_000L, "line $it") }

    private fun show(active: Int, count: Int, layout: FloatingLyricsLayout = FloatingLyricsLayout()) =
        floatingLyricLines(lyrics, mapOf(3_000L to "translated 2"), active, FloatingLyricsSettings(lineCount = count, layout = layout))

    @Test
    fun `other lines come after or around the current one`() {
        val around = FloatingLyricsLayout(otherLines = FloatingLyricsOtherLines.AROUND)
        assertEquals(listOf("line 2", "line 3", "line 4"), show(2, 3).map { it.text })
        assertEquals(listOf("line 1", "line 2", "line 3"), show(2, 3, around).map { it.text })
        assertEquals("line 2", show(2, 3, around).single { it.active }.text)
        assertEquals(listOf("line 5"), show(5, 3).map { it.text })
    }

    @Test
    fun `the intro shows a note and a line keeps its key while it moves`() {
        assertEquals(listOf(INTERLUDE, "line 0"), show(-1, 2).map { it.text })
        assertEquals(show(2, 2).last().key, show(3, 2).first().key)
    }

    @Test
    fun `translation goes below or takes the line's place`() {
        val below = show(2, 1, FloatingLyricsLayout(translation = FloatingLyricsTranslation.BELOW)).single()
        assertEquals("line 2" to "translated 2", below.text to below.translation)
        val replaced = show(2, 1, FloatingLyricsLayout(translation = FloatingLyricsTranslation.REPLACE)).single()
        assertEquals("translated 2", replaced.text)
        assertNull(replaced.translation)
    }

    @Test
    fun `the demo starts over as a new song`() {
        val settings = FloatingLyricsSettings()
        val last = demoLyricLines(lyrics, emptyMap(), 5, settings).single()
        val again = demoLyricLines(lyrics, emptyMap(), 6, settings).single()
        assertEquals("line 5" to "line 0", last.text to again.text)
        assertEquals(true, again.key > last.key)
    }

    @Test
    fun `the current line is the last one that has started`() {
        assertEquals(-1, activeLyricIndex(lyrics, 999L))
        assertEquals(0, activeLyricIndex(lyrics, 1_000L))
        assertEquals(5, activeLyricIndex(lyrics, 60_000L))
    }

    @Test
    fun `auto contrast changes the text with the card`() {
        fun textOn(card: Long) = floatingLyricsColors(
            FloatingLyricsSettings(cardColor = card, textColor = 0xFFFF0000, autoContrast = true),
            themeCard = Color.White,
            themeText = Color.Black,
        ).text
        assertEquals(Color.Black, textOn(0xFFFFFFFF))
        assertEquals(Color.White, textOn(0xFF101010))
        // Mid grey: black reads better although the luminance is below one half.
        assertEquals(Color.Black, textOn(0xFF888888))
    }

    @Test
    fun `a dropped window docks to the nearest side and to the exact middle`() {
        fun drop(left: Int, top: Int, movedX: Int, from: FloatingLyricsLayout = FloatingLyricsLayout()) = from.droppedAt(
            DropPoint(left, top, width = 400, height = 100, movedX = movedX),
            screenWidth = 1_000, screenHeight = 2_000, edgeGap = 20, sideSlop = 60, middleSlop = 40,
        )
        assertEquals(FloatingLyricsSide.LEFT, drop(40, 100, movedX = -260).side)
        assertEquals(FloatingLyricsSide.RIGHT, drop(560, 100, movedX = 260).side)
        assertEquals(FloatingLyricsSide.CENTER, drop(330, 100, movedX = 30).side)
        assertEquals(FLOATING_LYRICS_MIDDLE, drop(300, 970, movedX = 0).verticalPermille)
        assertEquals(1_000, drop(300, 1_900, movedX = 0).verticalPermille)
        assertEquals(50, drop(300, 100, movedX = 0).verticalPermille)
    }
}

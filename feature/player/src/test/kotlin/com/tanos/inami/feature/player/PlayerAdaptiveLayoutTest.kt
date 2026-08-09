package com.tanos.inami.feature.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerAdaptiveLayoutTest {
    @Test
    fun `one line title with comfortable space stays normal`() {
        assertEquals(
            PlayerMetadataDensity.NORMAL,
            density(titleLines = 1, gapDp = 24f),
        )
    }

    @Test
    fun `wrapped title enters compact density`() {
        assertEquals(
            PlayerMetadataDensity.COMPACT,
            density(titleLines = 2, gapDp = 24f),
        )
    }

    @Test
    fun `gap below hard minimum enters tight density`() {
        assertEquals(
            PlayerMetadataDensity.TIGHT,
            density(titleLines = 1, gapDp = 11f),
        )
    }

    @Test
    fun `large font scale enters tight density`() {
        assertEquals(
            PlayerMetadataDensity.TIGHT,
            density(titleLines = 1, gapDp = 24f, fontScale = 1.3f),
        )
    }

    @Test
    fun `tight density uses a wider exit threshold`() {
        assertEquals(
            PlayerMetadataDensity.TIGHT,
            resolvePlayerMetadataDensity(
                currentDensity = PlayerMetadataDensity.TIGHT,
                titleLineCount = 1,
                measuredGapDp = 18f,
                availableHeightDp = 760f,
                fontScale = 1f,
                isLandscape = false,
            ),
        )
    }

    @Test
    fun `tight layout preserves readability and movement caps`() {
        val layout = resolvePlayerAdaptiveLayout(
            density = PlayerMetadataDensity.TIGHT,
            baseLyricsFontSizeSp = 16f,
            baseLyricsLineHeightSp = 24f,
            measuredGapDp = 12f,
        )

        assertTrue(layout.lyricsFontSizeSp >= 14f)
        assertTrue(layout.lyricsLineHeightSp >= layout.lyricsFontSizeSp + 2f)
        assertTrue(layout.artworkOffsetDp >= -20f)
        assertEquals(1, layout.lyricsMaxLines)
    }

    @Test
    fun `artwork scales only after tight fallbacks are exhausted`() {
        val comfortable = resolvePlayerAdaptiveLayout(
            density = PlayerMetadataDensity.TIGHT,
            baseLyricsFontSizeSp = 20f,
            baseLyricsLineHeightSp = 26f,
            measuredGapDp = 8f,
        )
        val exhausted = resolvePlayerAdaptiveLayout(
            density = PlayerMetadataDensity.TIGHT,
            baseLyricsFontSizeSp = 16f,
            baseLyricsLineHeightSp = 24f,
            measuredGapDp = 8f,
        )

        assertEquals(1f, comfortable.artworkScale, 0f)
        assertEquals(0.95f, exhausted.artworkScale, 0f)
    }

    private fun density(
        titleLines: Int,
        gapDp: Float,
        fontScale: Float = 1f,
    ): PlayerMetadataDensity = resolvePlayerMetadataDensity(
        currentDensity = PlayerMetadataDensity.NORMAL,
        titleLineCount = titleLines,
        measuredGapDp = gapDp,
        availableHeightDp = 760f,
        fontScale = fontScale,
        isLandscape = false,
    )
}

package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerLyricsFontScaleTest {
    @Test
    fun defaultScalesShrinkPanelLyricsAndKeepOneLineLyrics() {
        assertEquals(0.85f, playerLyricsFontScale(DEFAULT_PLAYER_LYRICS_FONT_SCALE_PERCENT), 0f)
        assertEquals(1f, playerLyricsFontScale(DEFAULT_PLAYER_ONE_LINE_LYRICS_FONT_SCALE_PERCENT), 0f)
    }

    @Test
    fun scaleClampsToSupportedRange() {
        assertEquals(0.7f, playerLyricsFontScale(1), 0f)
        assertEquals(1.6f, playerLyricsFontScale(500), 0f)
    }
}

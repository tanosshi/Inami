package com.tanos.inami.feature.shell.uipresets

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverColorsTest {
    private fun cover(vararg parts: Pair<Int, Int>) =
        coverColorsOf(parts.flatMap { (rgb, count) -> List(count) { rgb } }.toIntArray())

    @Test
    fun `a mostly black cover glows in its two colours`() {
        val colors = cover(0x201E1F to 800, 0xE8D850 to 150, 0xF06048 to 60)!!

        assertTrue(colors.startGlow.red > colors.startGlow.blue && colors.startGlow.green > colors.startGlow.blue)
        assertTrue(colors.endGlow.red > colors.endGlow.green)
        assertNotEquals(colors.startGlow, colors.endGlow)
    }

    @Test
    fun `every hue stays bright enough for dark text`() {
        for (rgb in listOf(0x0000FF, 0xFF0000, 0x00FF00, 0x200040, 0x7F00FF, 0x003020)) {
            val colors = cover(rgb to 100)!!
            assertTrue(colors.startGlow.luminance() >= 0.5f)
            assertTrue(colors.endGlow.luminance() >= 0.5f)
        }
    }

    @Test
    fun `a grey cover glows neutral`() {
        for (rgb in listOf(0x000000, 0x808080, 0xFFFFFF)) {
            val colors = cover(rgb to 100)!!
            assertEquals(NeutralGlow, colors.startGlow)
            assertEquals(NeutralGlow, colors.endGlow)
        }
    }

    @Test
    fun `no pixels give no colours`() = assertNull(coverColorsOf(IntArray(0)))
}

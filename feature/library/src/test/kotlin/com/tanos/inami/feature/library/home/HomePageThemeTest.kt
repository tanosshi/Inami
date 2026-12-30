package com.tanos.inami.feature.library.home

import androidx.compose.ui.graphics.Color
import com.tanos.inami.designsystem.theme.ThemePresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePageThemeTest {
    private val seeds = listOf(0xFF6750A4, 0xFFB3261E, 0xFF386A20, 0xFFFFD600, 0xFF00639B, 0xFF808080)
    private val schemes = listOf(false, true).flatMap { dark ->
        ThemePresets.all.map { "${it.id} dark=$dark" to it.scheme(dark) } +
            seeds.map { "seed ${it.toString(16)} dark=$dark" to ThemePresets.schemeFromSeed(it, dark) }
    }

    @Test
    fun `text stays readable on the coloured page in every theme`() {
        schemes.forEach { (name, base) ->
            val page = homePageScheme(base)
            if (base.surface == Color.Black) return@forEach
            assertEquals(name, base.primaryContainer, page.surface)
            val under = listOf(page.surface, page.surfaceContainerLow, page.surfaceContainer, page.surfaceContainerHigh, page.surfaceContainerHighest, page.primaryContainer, page.secondaryContainer)
            under.forEach { assertTrue("$name text ${contrast(page.onSurface, it)}", contrast(page.onSurface, it) >= 4.5f) }
            assertTrue("$name quiet text ${contrast(page.onSurfaceVariant, page.surface)}", contrast(page.onSurfaceVariant, page.surface) >= 3.8f)
            assertTrue("$name accent", contrast(page.primary, page.surface) >= 3f)
        }
    }

    @Test
    fun `a black page stays black`() {
        val black = ThemePresets.toAmoled(ThemePresets.schemeFromSeed(0xFF6750A4, dark = true))
        assertEquals(Color.Black, homePageScheme(black).surface)
    }
}

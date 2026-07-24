package com.tanos.inami.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {

    @Test
    fun `default light and dark schemes keep readable content contrast`() {
        listOf(ThemePresets.brandLight, ThemePresets.brandDark).forEach { scheme ->
            assertReadable(scheme, "primary", scheme.primary, scheme.onPrimary)
            assertReadable(scheme, "surface", scheme.surface, scheme.onSurface)
            assertReadable(scheme, "background", scheme.background, scheme.onBackground)
            assertReadable(scheme, "error", scheme.error, scheme.onError)
        }
    }

    private fun assertReadable(
        scheme: ColorScheme,
        role: String,
        background: Color,
        foreground: Color,
    ) {
        val ratio = contrastRatio(background, foreground)
        assertTrue(
            "${scheme.hashCode()} $role contrast was $ratio",
            ratio >= MINIMUM_TEXT_CONTRAST,
        )
    }

    private fun contrastRatio(first: Color, second: Color): Float {
        val firstLuminance = first.luminance()
        val secondLuminance = second.luminance()
        return (max(firstLuminance, secondLuminance) + 0.05f) /
            (min(firstLuminance, secondLuminance) + 0.05f)
    }

    private companion object {
        const val MINIMUM_TEXT_CONTRAST = 4.5f
    }
}

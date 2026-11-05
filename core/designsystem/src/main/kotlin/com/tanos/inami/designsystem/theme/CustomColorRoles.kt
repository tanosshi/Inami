package com.tanos.inami.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.ktx.harmonizeWithPrimary

@Immutable
data class CustomColorRoles(
    val color: Color,
    val onColor: Color,
    val container: Color,
    val onContainer: Color,
)

/** Amber for "careful" states; Material has no warning role. */
val WarningSeed = Color(0xFFFFB94C)

/**
 * Colour roles for a hue Material has no slot for. The seed is harmonised toward the current primary,
 * then expanded into a tonal scheme, so it follows dark mode, album colours and contrast like a real role.
 */
@Composable
fun rememberCustomColorRoles(seed: Color): CustomColorRoles {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    return remember(seed, scheme.primary, dark) {
        val tones = dynamicColorScheme(
            seedColor = scheme.harmonizeWithPrimary(seed),
            isDark = dark,
            isAmoled = false,
            neutralVariant = null,
            style = PaletteStyle.TonalSpot,
        )
        CustomColorRoles(tones.primary, tones.onPrimary, tones.primaryContainer, tones.onPrimaryContainer)
    }
}

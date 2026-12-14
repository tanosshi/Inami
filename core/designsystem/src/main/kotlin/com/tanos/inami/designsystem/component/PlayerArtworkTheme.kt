package com.tanos.inami.designsystem.component

import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.designsystem.theme.LocalUntintedColorScheme
import com.tanos.inami.designsystem.theme.LocalPlayerCoverTint

@Immutable
class ArtworkSchemes(val light: ColorScheme, val dark: ColorScheme)

@Composable
fun UntintedSurfaces(content: @Composable () -> Unit) {
    val untinted = LocalUntintedColorScheme.current
    if (untinted == null || untinted === MaterialTheme.colorScheme || LocalPlayerCoverTint.current > 0f) content()
    else MaterialTheme(colorScheme = untinted, content = content)
}

/**
 * Re-colours only the player from the current artwork. Roles come from a generated Material scheme,
 * so contrast pairs stay valid; AMOLED keeps its true-black surfaces. Colours cross-fade on
 * [animationSpec] (a slow effects spring by default) when the track changes.
 */
@Composable
fun PlayerArtworkTheme(
    schemes: ArtworkSchemes?,
    animationSpec: FiniteAnimationSpec<Color> = InamiMotion.current.slowEffects(),
    content: @Composable () -> Unit,
) {
    val base = LocalUntintedColorScheme.current ?: MaterialTheme.colorScheme
    val dark = base.surface.luminance() < 0.5f
    val amoled = base.surface == Color.Black
    val target = schemes?.let { if (dark) it.dark else it.light }
        ?.let { if (amoled) ThemePresets.toAmoled(it) else it }
        ?: base
    val spec = animationSpec
    @Composable
    fun animated(color: Color, label: String): Color = animateColorAsState(color, spec, label = label).value

    val scheme = base.copy(
        primary = animated(target.primary, "primary"),
        onPrimary = animated(target.onPrimary, "onPrimary"),
        primaryContainer = animated(target.primaryContainer, "primaryContainer"),
        onPrimaryContainer = animated(target.onPrimaryContainer, "onPrimaryContainer"),
        secondary = animated(target.secondary, "secondary"),
        secondaryContainer = animated(target.secondaryContainer, "secondaryContainer"),
        onSecondaryContainer = animated(target.onSecondaryContainer, "onSecondaryContainer"),
        tertiary = animated(target.tertiary, "tertiary"),
        surface = animated(target.surface, "surface"),
        onSurface = animated(target.onSurface, "onSurface"),
        onSurfaceVariant = animated(target.onSurfaceVariant, "onSurfaceVariant"),
        surfaceVariant = animated(target.surfaceVariant, "surfaceVariant"),
        surfaceContainer = animated(target.surfaceContainer, "surfaceContainer"),
        surfaceContainerHigh = animated(target.surfaceContainerHigh, "surfaceContainerHigh"),
        surfaceContainerHighest = animated(target.surfaceContainerHighest, "surfaceContainerHighest"),
        outlineVariant = animated(target.outlineVariant, "outlineVariant"),
    )
    val playerTint = LocalPlayerCoverTint.current
    val tinted = if (playerTint > 0f) ThemePresets.toCoverTinted(scheme, dark, playerTint) else scheme
    MaterialTheme(colorScheme = tinted, content = content)
}

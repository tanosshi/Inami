package com.tanos.inami.feature.player.style

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.tanos.inami.model.PlayerStyle
import kotlin.math.pow

internal val LocalPlayerStyle = staticCompositionLocalOf { PlayerStyle() }

@Immutable
internal data class PlayerTint(val glass: Color, val accent: Color) {
    companion object {
        val None = PlayerTint(Color.Unspecified, Color.Unspecified)
    }
}

internal val LocalPlayerTint = staticCompositionLocalOf { PlayerTint.None }

internal val playerInk: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.onSurface

internal val playerPaper: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface

internal fun BackdropColors.toTint(): PlayerTint = PlayerTint(
    glass = lerp(edges[1], accent, 0.25f).deepened(GlassMaxLuminance),
    accent = accent.deepened(AccentMaxLuminance),
)

@Composable
internal fun PlayerStyleTheme(
    style: PlayerStyle,
    forceImmersive: Boolean = false,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalPlayerStyle provides style) {
        if (!style.immersive && !forceImmersive) {
            content()
            return@CompositionLocalProvider
        }
        val scheme = MaterialTheme.colorScheme.copy(
            primary = Color.White,
            onPrimary = Color.Black,
            primaryContainer = Color.White.copy(alpha = 0.22f),
            onPrimaryContainer = Color.White,
            secondary = Color.White.copy(alpha = 0.85f),
            secondaryContainer = Color.White.copy(alpha = 0.22f),
            onSecondaryContainer = Color.White,
            tertiary = Color.White.copy(alpha = 0.85f),
            surface = ImmersiveSurface,
            onSurface = Color.White,
            onSurfaceVariant = Color.White.copy(alpha = 0.62f),
            surfaceVariant = Color.White.copy(alpha = 0.24f),
            surfaceContainer = Color.Black.copy(alpha = 0.22f),
            surfaceContainerHigh = Color.Black.copy(alpha = 0.28f),
            surfaceContainerHighest = Color.White.copy(alpha = 0.14f),
            outline = Color.White.copy(alpha = 0.4f),
            outlineVariant = Color.White.copy(alpha = 0.18f),
        )
        MaterialTheme(colorScheme = scheme) {
            CompositionLocalProvider(LocalContentColor provides Color.White, content = content)
        }
    }
}

@Composable
internal fun Modifier.glass(shape: Shape, active: Boolean = false, tint: Color = Color.Unspecified): Modifier {
    val ink = MaterialTheme.colorScheme.onSurface
    val base = when {
        tint != Color.Unspecified -> tint
        LocalPlayerTint.current.glass != Color.Unspecified -> LocalPlayerTint.current.glass
        else -> null
    }
    val fill = if (base != null) {
        val lifted = Color.White.copy(alpha = if (active) 0.22f else 0.08f).compositeOver(base)
        Brush.verticalGradient(listOf(lifted.copy(alpha = 0.78f), base.copy(alpha = 0.58f)))
    } else {
        val alpha = if (active) 0.26f else 0.12f
        Brush.verticalGradient(listOf(ink.copy(alpha = alpha + 0.04f), ink.copy(alpha = alpha - 0.04f)))
    }
    val edge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.05f)))
    return this
        .clip(shape)
        .background(fill, shape)
        .border(1.dp, edge, shape)
}

@Composable
internal fun Modifier.accentDisc(shape: Shape): Modifier {
    val accent = LocalPlayerTint.current.accent.takeIf { it != Color.Unspecified } ?: MaterialTheme.colorScheme.primaryContainer
    val edge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.04f)))
    return this.clip(shape).background(accent, shape).border(1.dp, edge, shape)
}

@Composable
internal fun Modifier.softDisc(shape: Shape): Modifier =
    this.clip(shape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f), shape)

internal fun Color.deepened(maxLuminance: Float): Color {
    val luminance = luminance()
    if (luminance <= maxLuminance || luminance <= 0f) return this
    val scale = (maxLuminance / luminance).toDouble().pow(1.0 / 2.2).toFloat()
    return Color(red * scale, green * scale, blue * scale, alpha)
}

private val ImmersiveSurface = Color(0xFF0E0E10)
private const val GlassMaxLuminance = 0.07f
private const val AccentMaxLuminance = 0.22f

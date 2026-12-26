package com.tanos.inami.feature.player.expressive

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.tanos.inami.model.ExpressiveLayout
import com.tanos.inami.model.ExpressiveStyle
import com.tanos.inami.model.ExpressiveTone

@Immutable
internal data class LookPair(val container: Color, val ink: Color)

/** The colours of one expressive player: a page, and what stands on it. Every pair is a Material container and its own ink. */
@Immutable
internal data class LookColors(
    val page: LookPair,
    /** The play button and other single accents. */
    val accent: LookPair,
    /** Skip buttons. */
    val side: LookPair,
    /** Quiet tiles and the button group. */
    val tile: LookPair,
    /** A button that is switched on. */
    val selected: LookPair,
    /** The one tile that stands out, usually Like. */
    val highlight: LookPair,
    /** The big card some layouts put their song on. */
    val card: LookPair,
    /** Buttons standing on that card. */
    val onCard: LookPair,
    private val plainPage: Boolean = false,
) {
    /** A bar on a plain page takes the accent; on a coloured one only the ink stands out enough. */
    val barColor: Color get() = if (plainPage) accent.container else page.ink
}

/** Marks the one point that matters, apart from the accent it stands on. */
internal val LookColors.pointer: Color
    get() = if (selected.container == accent.container) highlight.container else selected.container

internal val LocalLookColors = staticCompositionLocalOf<LookColors> { error("No look colours") }

private val ExpressiveStyle.resolvedTone: ExpressiveTone
    get() = when {
        tone != ExpressiveTone.AUTO -> tone
        layout == ExpressiveLayout.HEADLINE -> ExpressiveTone.PRIMARY
        layout == ExpressiveLayout.LOUD_LYRICS -> ExpressiveTone.TERTIARY
        layout == ExpressiveLayout.ONE_LINE -> ExpressiveTone.SECONDARY
        else -> ExpressiveTone.NEUTRAL
    }

internal fun lookColors(style: ExpressiveStyle, scheme: ColorScheme, immersive: Boolean): LookColors {
    val primary = LookPair(scheme.primary, scheme.onPrimary)
    val primarySoft = LookPair(scheme.primaryContainer, scheme.onPrimaryContainer)
    val secondarySoft = LookPair(scheme.secondaryContainer, scheme.onSecondaryContainer)
    val tertiary = LookPair(scheme.tertiary, scheme.onTertiary)
    val tertiarySoft = LookPair(scheme.tertiaryContainer, scheme.onTertiaryContainer)
    val surface = LookPair(scheme.surface, scheme.onSurface)
    if (immersive) {
        val veil = LookPair(scheme.surfaceContainerHighest, scheme.onSurface)
        return LookColors(
            page = LookPair(Color.Transparent, scheme.onSurface),
            accent = primary,
            side = secondarySoft,
            tile = veil,
            selected = primary,
            highlight = secondarySoft,
            card = LookPair(scheme.surfaceContainerHigh, scheme.onSurface),
            onCard = secondarySoft,
        )
    }
    return when (style.resolvedTone) {
        ExpressiveTone.AUTO, ExpressiveTone.NEUTRAL -> LookColors(
            page = surface,
            accent = primary,
            side = secondarySoft,
            tile = LookPair(scheme.surfaceContainerHigh, scheme.onSurface),
            selected = tertiary,
            highlight = tertiarySoft,
            card = primarySoft,
            onCard = surface,
            plainPage = true,
        )
        ExpressiveTone.PRIMARY -> LookColors(primarySoft, primary, surface, surface, primary, tertiarySoft, surface, primarySoft)
        ExpressiveTone.SECONDARY -> LookColors(
            page = secondarySoft,
            accent = LookPair(scheme.secondary, scheme.onSecondary),
            side = surface,
            tile = surface,
            selected = LookPair(scheme.secondary, scheme.onSecondary),
            highlight = tertiarySoft,
            card = surface,
            onCard = secondarySoft,
        )
        ExpressiveTone.TERTIARY -> LookColors(tertiarySoft, tertiary, surface, surface, tertiary, primarySoft, surface, tertiarySoft)
    }
}

/**
 * Shared player parts read their colours from the theme. On a coloured container those roles no longer have contrast,
 * so inside [on] the text and progress roles become that container's own ink.
 */
@Composable
internal fun InkOn(on: LookPair, accent: Color = on.ink, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val inked = remember(scheme, on, accent) {
        scheme.copy(
            primary = accent,
            onSurface = on.ink,
            onSurfaceVariant = on.ink.copy(alpha = QuietInk),
            surfaceVariant = on.ink.copy(alpha = TrackInk),
            outlineVariant = on.ink.copy(alpha = TrackInk),
            secondaryContainer = on.ink.copy(alpha = ActiveInk),
            onSecondaryContainer = on.ink,
        )
    }
    MaterialTheme(colorScheme = inked) {
        CompositionLocalProvider(LocalContentColor provides on.ink, content = content)
    }
}

private const val QuietInk = 0.78f
private const val TrackInk = 0.24f
private const val ActiveInk = 0.16f

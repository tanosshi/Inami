package com.tanos.inami.feature.recap.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.PaletteStyle
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.feature.recap.deck.RecapChapter

@Immutable
data class RecapTone(
    val scheme: ColorScheme,
    val ground: Color,
    val ink: Color,
    val inkMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val shape: Color,
) {
    val isLight: Boolean get() = ground.luminance() > 0.5f
}

enum class ToneRecipe(val style: PaletteStyle, val dark: Boolean) {
    OPENING(PaletteStyle.Expressive, true),
    TIME(PaletteStyle.TonalSpot, true),
    CLOCK(PaletteStyle.Vibrant, true),
    SEASONS(PaletteStyle.Vibrant, false),
    ARTIST(PaletteStyle.Fidelity, true),
    SONGS(PaletteStyle.Rainbow, true),
    REPEAT(PaletteStyle.Expressive, false),
    ALMOST(PaletteStyle.Content, false),
    DISCOVERIES(PaletteStyle.FruitSalad, true),
    COLLECTION(PaletteStyle.TonalSpot, false),
    SOURCES(PaletteStyle.Vibrant, true),
    HABITS(PaletteStyle.Neutral, true),
    SUMMARY(PaletteStyle.Expressive, true),
    ;

    fun tone(scheme: ColorScheme): RecapTone = when (this) {
        CLOCK -> RecapTone(
            scheme, scheme.primaryContainer, scheme.onPrimaryContainer, scheme.onPrimaryContainer.copy(alpha = 0.78f),
            scheme.tertiary, scheme.onTertiary, scheme.primary,
        )
        SONGS -> RecapTone(
            scheme, scheme.secondaryContainer, scheme.onSecondaryContainer, scheme.onSecondaryContainer.copy(alpha = 0.78f),
            scheme.tertiary, scheme.onTertiary, scheme.secondary,
        )
        REPEAT -> RecapTone(
            scheme, scheme.tertiaryContainer, scheme.onTertiaryContainer, scheme.onTertiaryContainer.copy(alpha = 0.78f),
            scheme.tertiary, scheme.onTertiary, scheme.tertiary,
        )
        SOURCES -> RecapTone(
            scheme, scheme.tertiaryContainer, scheme.onTertiaryContainer, scheme.onTertiaryContainer.copy(alpha = 0.78f),
            scheme.primary, scheme.onPrimary, scheme.primary,
        )
        ALMOST, HABITS -> RecapTone(
            scheme, scheme.surfaceContainerLow, scheme.onSurface, scheme.onSurfaceVariant,
            scheme.secondary, scheme.onSecondary, scheme.secondaryContainer,
        )
        OPENING, SUMMARY -> RecapTone(
            scheme, scheme.surfaceContainerLowest, scheme.onSurface, scheme.onSurfaceVariant,
            scheme.primary, scheme.onPrimary, scheme.primaryContainer,
        )
        COLLECTION -> RecapTone(
            scheme, scheme.surface, scheme.onSurface, scheme.onSurfaceVariant,
            scheme.tertiary, scheme.onTertiary, scheme.tertiaryContainer,
        )
        else -> RecapTone(
            scheme, scheme.surface, scheme.onSurface, scheme.onSurfaceVariant,
            scheme.primary, scheme.onPrimary, scheme.primaryContainer,
        )
    }

    companion object {
        fun of(chapter: RecapChapter): ToneRecipe = when (chapter) {
            is RecapChapter.Opening -> OPENING
            is RecapChapter.Time -> TIME
            is RecapChapter.Clock -> CLOCK
            is RecapChapter.Seasons -> SEASONS
            is RecapChapter.Artist -> ARTIST
            is RecapChapter.Songs -> SONGS
            is RecapChapter.Repeat -> REPEAT
            is RecapChapter.Almost -> ALMOST
            is RecapChapter.Discoveries -> DISCOVERIES
            is RecapChapter.Collection -> COLLECTION
            is RecapChapter.Sources -> SOURCES
            is RecapChapter.Habits -> HABITS
            RecapChapter.Summary -> SUMMARY
        }
    }
}

fun recapTones(seed: Long): Map<ToneRecipe, RecapTone> = ToneRecipe.entries.associateWith { recipe ->
    recipe.tone(ThemePresets.schemeFromSeed(seed, dark = recipe.dark, style = recipe.style))
}

val FallbackSeed: Long = ThemePresets.brandDark.primary.toArgb().toLong() and 0xFFFFFFFFL

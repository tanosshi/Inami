package com.tanos.inami.feature.lyrics.overlay

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.tanos.inami.model.FloatingLyricsSettings

/** [outline] is drawn around the letters when nothing is behind them, so they stay readable over any app. */
@Immutable
data class FloatingLyricsColors(
    val card: Color,
    val text: Color,
    val otherText: Color,
    val outline: Color? = null,
)

fun floatingLyricsColors(settings: FloatingLyricsSettings, scheme: ColorScheme): FloatingLyricsColors =
    floatingLyricsColors(settings, themeCard = scheme.surfaceContainerHigh, themeText = scheme.onSurface)

internal fun floatingLyricsColors(settings: FloatingLyricsSettings, themeCard: Color, themeText: Color): FloatingLyricsColors {
    val chosen = settings.textColor?.let { Color(it) }
    if (settings.noBackground) {
        val text = if (settings.autoContrast) Color.White else chosen ?: themeText
        return FloatingLyricsColors(
            card = Color.Transparent,
            text = text,
            otherText = settings.otherText(text),
            outline = if (settings.autoContrast) Color.Black else null,
        )
    }
    val card = settings.cardColor?.let { Color(it) } ?: themeCard
    val text = when {
        settings.autoContrast -> readableOn(card)
        chosen != null -> chosen
        // The theme's text colour only suits the theme's own card.
        settings.cardColor != null -> readableOn(card)
        else -> themeText
    }
    return FloatingLyricsColors(card = card, text = text, otherText = settings.otherText(text))
}

private fun FloatingLyricsSettings.otherText(main: Color): Color =
    layout.otherColor?.takeUnless { autoContrast }?.let { Color(it) } ?: main

/** Black or white, whichever has the higher WCAG contrast ratio. The two are equal at a luminance of 0.179, not 0.5. */
internal fun readableOn(background: Color): Color {
    val luminance = background.luminance()
    val withWhite = 1.05f / (luminance + 0.05f)
    val withBlack = (luminance + 0.05f) / 0.05f
    return if (withBlack >= withWhite) Color.Black else Color.White
}

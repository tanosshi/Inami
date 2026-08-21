package com.tanos.inami.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.tanos.inami.designsystem.theme.ResolvedThemePreset
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.UiPreset
import com.tanos.inami.resources.*
import com.tanos.inami.resources.Res
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.Font

@Composable
fun SharedInamiTheme(
    preset: ResolvedThemePreset = ThemePresets.default,
    darkTheme: Boolean = isSystemInDarkTheme(),
    customSeedColor: Long? = null,
    amoledDark: Boolean = false,
    cornerRadiusDp: Int? = null,
    appFont: AppFont = AppFont.AUTO,
    uiPreset: UiPreset = UiPreset.DEFAULT,
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    content: @Composable () -> Unit,
) {
    val baseScheme = customSeedColor?.let { seed ->
        ThemePresets.schemeFromSeed(seed, dark = darkTheme)
    } ?: preset.scheme(darkTheme)
    val resolvedScheme = if (darkTheme && amoledDark) {
        ThemePresets.toAmoled(baseScheme)
    } else {
        baseScheme
    }
    val colorScheme = animatedColorScheme(resolvedScheme, animationSpeed)

    CompositionLocalProvider(LocalHapticController provides NoOpHapticFeedback) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = inamiTypography(preset.typography, appFont, uiPreset),
            shapes = cornerRadiusDp?.let(::shapesFromRadius) ?: preset.shapes,
            content = content,
        )
    }
}

@Composable
private fun animatedColorScheme(target: ColorScheme, speed: AnimationSpeed): ColorScheme {
    val duration = when (speed) {
        AnimationSpeed.NONE -> 0
        AnimationSpeed.FAST -> 280
        AnimationSpeed.SLOW -> 560
    }
    @Composable fun animated(color: androidx.compose.ui.graphics.Color) =
        animateColorAsState(color, tween(duration), label = "theme color").value
    return target.copy(
        primary = animated(target.primary),
        onPrimary = animated(target.onPrimary),
        primaryContainer = animated(target.primaryContainer),
        onPrimaryContainer = animated(target.onPrimaryContainer),
        secondary = animated(target.secondary),
        onSecondary = animated(target.onSecondary),
        secondaryContainer = animated(target.secondaryContainer),
        onSecondaryContainer = animated(target.onSecondaryContainer),
        tertiary = animated(target.tertiary),
        onTertiary = animated(target.onTertiary),
        tertiaryContainer = animated(target.tertiaryContainer),
        onTertiaryContainer = animated(target.onTertiaryContainer),
        background = animated(target.background),
        onBackground = animated(target.onBackground),
        surface = animated(target.surface),
        onSurface = animated(target.onSurface),
        surfaceVariant = animated(target.surfaceVariant),
        onSurfaceVariant = animated(target.onSurfaceVariant),
        error = animated(target.error),
        onError = animated(target.onError),
        errorContainer = animated(target.errorContainer),
        onErrorContainer = animated(target.onErrorContainer),
        outline = animated(target.outline),
        outlineVariant = animated(target.outlineVariant),
        inverseSurface = animated(target.inverseSurface),
        inverseOnSurface = animated(target.inverseOnSurface),
        inversePrimary = animated(target.inversePrimary),
        surfaceTint = animated(target.surfaceTint),
        scrim = animated(target.scrim),
    )
}

@Composable
fun appFontFamily(
    font: AppFont,
    uiPreset: UiPreset = UiPreset.DEFAULT,
): FontFamily = when (font) {
    AppFont.SYSTEM -> FontFamily.Default
    AppFont.DEFAULT_SANS -> FontFamily.SansSerif
    AppFont.GOOGLE_SANS -> googleSansFamily()
    AppFont.SPOTIFY_AVENIR_NEXT -> avenirNextFamily()
    AppFont.SPOTIFY_CIRCULAR -> circularFamily()
    AppFont.YOUTUBE_ROBOTO -> youtubeFamily()
    AppFont.SAMSUNG_SANS -> samsungFamily()
    AppFont.AUTO -> when (uiPreset) {
        UiPreset.SPOTIFY -> circularFamily()
        UiPreset.YOUTUBE_MUSIC -> youtubeFamily()
        UiPreset.SAMSUNG_MUSIC -> samsungFamily()
        UiPreset.DEFAULT -> youtubeFamily()
    }
}

@Composable
private fun avenirNextFamily() = FontFamily(
        Font(Res.font.spotify_avenir_next_demi_bold, FontWeight.Normal),
        Font(Res.font.spotify_avenir_next_demi_bold, FontWeight.Medium),
        Font(Res.font.spotify_avenir_next_demi_bold, FontWeight.SemiBold),
        Font(Res.font.spotify_avenir_next_bold, FontWeight.Bold),
    )

@Composable
private fun circularFamily() = FontFamily(
        Font(Res.font.circular_std_book, FontWeight.Normal),
        Font(Res.font.circular_std_book, FontWeight.Medium),
        Font(Res.font.circular_std_bold, FontWeight.SemiBold),
        Font(Res.font.circular_std_bold, FontWeight.Bold),
    )

@Composable
private fun youtubeFamily() = FontFamily(
        Font(Res.font.ytm_roboto_regular, FontWeight.Normal),
        Font(Res.font.ytm_roboto_medium, FontWeight.Medium),
        Font(Res.font.ytm_roboto_bold, FontWeight.Bold),
    )

@Composable
private fun googleSansFamily() = FontFamily(
        Font(Res.font.google_sans_regular, FontWeight.Normal),
        Font(Res.font.google_sans_medium, FontWeight.Medium),
        Font(Res.font.google_sans_bold, FontWeight.SemiBold),
        Font(Res.font.google_sans_bold, FontWeight.Bold),
    )

@Composable
private fun samsungFamily() = FontFamily(
        Font(Res.font.variable_one_ui_sans, FontWeight.Normal),
    )

@Composable
fun inamiTypography(
    base: Typography,
    font: AppFont,
    uiPreset: UiPreset,
): Typography {
    val family = appFontFamily(font, uiPreset)
    return remember(base, family) { base.withFontFamily(family) }
}

private fun Typography.withFontFamily(family: FontFamily) = copy(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

private fun shapesFromRadius(radiusDp: Int): Shapes {
    val radius = radiusDp.coerceIn(0, 48).dp
    return Shapes(
        extraSmall = RoundedCornerShape(radius * 0.25f),
        small = RoundedCornerShape(radius * 0.5f),
        medium = RoundedCornerShape(radius),
        large = RoundedCornerShape(radius * 1.25f),
        extraLarge = RoundedCornerShape(radius * 1.75f),
    )
}

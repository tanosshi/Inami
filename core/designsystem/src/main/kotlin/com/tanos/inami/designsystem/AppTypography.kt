package com.tanos.inami.designsystem

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.UiPreset
import androidx.compose.ui.text.font.Font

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
        Font(R.font.spotify_avenir_next_demi_bold, FontWeight.Normal),
        Font(R.font.spotify_avenir_next_demi_bold, FontWeight.Medium),
        Font(R.font.spotify_avenir_next_demi_bold, FontWeight.SemiBold),
        Font(R.font.spotify_avenir_next_bold, FontWeight.Bold),
    )

@Composable
private fun circularFamily() = FontFamily(
        Font(R.font.circular_std_book, FontWeight.Normal),
        Font(R.font.circular_std_book, FontWeight.Medium),
        Font(R.font.circular_std_bold, FontWeight.SemiBold),
        Font(R.font.circular_std_bold, FontWeight.Bold),
    )

@Composable
private fun youtubeFamily() = FontFamily(
        Font(R.font.ytm_roboto_regular, FontWeight.Normal),
        Font(R.font.ytm_roboto_medium, FontWeight.Medium),
        Font(R.font.ytm_roboto_bold, FontWeight.Bold),
    )

@Composable
private fun googleSansFamily() = FontFamily(
        Font(R.font.google_sans_regular, FontWeight.Normal),
        Font(R.font.google_sans_medium, FontWeight.Medium),
        Font(R.font.google_sans_bold, FontWeight.SemiBold),
        Font(R.font.google_sans_bold, FontWeight.Bold),
    )

@Composable
private fun samsungFamily() = FontFamily(
        Font(R.font.variable_one_ui_sans, FontWeight.Normal),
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

private fun Typography.withFontFamily(family: FontFamily): Typography {
    fun TextStyle.withFamily() = copy(fontFamily = family)
    return copy(
        displayLarge = displayLarge.withFamily(),
        displayMedium = displayMedium.withFamily(),
        displaySmall = displaySmall.withFamily(),
        headlineLarge = headlineLarge.withFamily(),
        headlineMedium = headlineMedium.withFamily(),
        headlineSmall = headlineSmall.withFamily(),
        titleLarge = titleLarge.withFamily(),
        titleMedium = titleMedium.withFamily(),
        titleSmall = titleSmall.withFamily(),
        bodyLarge = bodyLarge.withFamily(),
        bodyMedium = bodyMedium.withFamily(),
        bodySmall = bodySmall.withFamily(),
        labelLarge = labelLarge.withFamily(),
        labelMedium = labelMedium.withFamily(),
        labelSmall = labelSmall.withFamily(),
        displayLargeEmphasized = displayLargeEmphasized.withFamily(),
        displayMediumEmphasized = displayMediumEmphasized.withFamily(),
        displaySmallEmphasized = displaySmallEmphasized.withFamily(),
        headlineLargeEmphasized = headlineLargeEmphasized.withFamily(),
        headlineMediumEmphasized = headlineMediumEmphasized.withFamily(),
        headlineSmallEmphasized = headlineSmallEmphasized.withFamily(),
        titleLargeEmphasized = titleLargeEmphasized.withFamily(),
        titleMediumEmphasized = titleMediumEmphasized.withFamily(),
        titleSmallEmphasized = titleSmallEmphasized.withFamily(),
        bodyLargeEmphasized = bodyLargeEmphasized.withFamily(),
        bodyMediumEmphasized = bodyMediumEmphasized.withFamily(),
        bodySmallEmphasized = bodySmallEmphasized.withFamily(),
        labelLargeEmphasized = labelLargeEmphasized.withFamily(),
        labelMediumEmphasized = labelMediumEmphasized.withFamily(),
        labelSmallEmphasized = labelSmallEmphasized.withFamily(),
    )
}

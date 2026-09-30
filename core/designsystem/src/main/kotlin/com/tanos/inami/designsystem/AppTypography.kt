package com.tanos.inami.designsystem

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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

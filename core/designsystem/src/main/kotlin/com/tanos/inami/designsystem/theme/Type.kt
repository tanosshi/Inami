package com.tanos.inami.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Preset type scales. Bundled families top out at Bold, so a preset that strengthens a baseline style
 * caps it at SemiBold and moves the matching emphasized style to Bold; emphasis always stays heavier.
 */
internal object InamiType {

    val Default: Typography = Typography()

    val YouTubeMusic: Typography = Typography().run {
        copy(
            displayLarge = displayLarge.copy(fontWeight = FontWeight.Medium),
            displayLargeEmphasized = displayLargeEmphasized.copy(fontWeight = FontWeight.Bold),
            headlineMedium = headlineMedium.copy(fontWeight = FontWeight.SemiBold),
            headlineMediumEmphasized = headlineMediumEmphasized.copy(fontWeight = FontWeight.Bold),
            titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
            titleLargeEmphasized = titleLargeEmphasized.copy(fontWeight = FontWeight.Bold),
            labelLarge = labelLarge.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.1.sp),
            labelLargeEmphasized = labelLargeEmphasized.copy(letterSpacing = 0.1.sp),
        )
    }

    val PlayfulPink: Typography = Typography().run {
        copy(
            displayLarge = displayLarge.copy(fontWeight = FontWeight.SemiBold),
            displayLargeEmphasized = displayLargeEmphasized.copy(fontWeight = FontWeight.Bold),
            displayMedium = displayMedium.copy(fontWeight = FontWeight.SemiBold),
            displayMediumEmphasized = displayMediumEmphasized.copy(fontWeight = FontWeight.Bold),
            headlineLarge = headlineLarge.copy(fontWeight = FontWeight.SemiBold),
            headlineLargeEmphasized = headlineLargeEmphasized.copy(fontWeight = FontWeight.Bold),
            titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
            titleLargeEmphasized = titleLargeEmphasized.copy(fontWeight = FontWeight.Bold),
            bodyLarge = bodyLarge.copy(fontFamily = FontFamily.SansSerif),
            bodyLargeEmphasized = bodyLargeEmphasized.copy(fontFamily = FontFamily.SansSerif),
        )
    }

    val Spotify: Typography = Typography().run {
        copy(
            titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
            titleLargeEmphasized = titleLargeEmphasized.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
            titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
            titleMediumEmphasized = titleMediumEmphasized.copy(fontWeight = FontWeight.Bold),
            bodyMedium = bodyMedium.copy(letterSpacing = 0.sp),
            bodyMediumEmphasized = bodyMediumEmphasized.copy(letterSpacing = 0.sp),
            labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
            labelLargeEmphasized = labelLargeEmphasized.copy(fontWeight = FontWeight.Bold),
        )
    }

    val SharpDark: Typography = Typography().run {
        val sharp = TextStyle(fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp)
        val sharpEmphasized = TextStyle(fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
        copy(
            displayLarge = displayLarge.merge(sharp),
            displayLargeEmphasized = displayLargeEmphasized.merge(sharpEmphasized),
            headlineLarge = headlineLarge.merge(sharp),
            headlineLargeEmphasized = headlineLargeEmphasized.merge(sharpEmphasized),
            titleLarge = titleLarge.merge(sharp),
            titleLargeEmphasized = titleLargeEmphasized.merge(sharpEmphasized),
            labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp),
            labelLargeEmphasized = labelLargeEmphasized.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
        )
    }
}

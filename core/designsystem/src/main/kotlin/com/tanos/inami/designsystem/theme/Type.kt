package com.tanos.inami.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

internal object InamiType {

    val Default: Typography = Typography()

    val YouTubeMusic: Typography = Typography().run {
        copy(
            displayLarge = displayLarge.copy(fontWeight = FontWeight.Medium),
            headlineMedium = headlineMedium.copy(fontWeight = FontWeight.SemiBold),
            titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
            labelLarge = labelLarge.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.1.sp),
        )
    }

    val PlayfulPink: Typography = Typography().run {
        copy(
            displayLarge = displayLarge.copy(fontWeight = FontWeight.Bold),
            displayMedium = displayMedium.copy(fontWeight = FontWeight.Bold),
            headlineLarge = headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
            titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold),
            bodyLarge = bodyLarge.copy(fontFamily = FontFamily.SansSerif),
        )
    }

    val Spotify: Typography = Typography().run {
        copy(
            titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
            titleMedium = titleMedium.copy(fontWeight = FontWeight.Bold),
            bodyMedium = bodyMedium.copy(letterSpacing = 0.sp),
            labelLarge = labelLarge.copy(fontWeight = FontWeight.Bold),
        )
    }

    val SharpDark: Typography = Typography().run {
        val sharp = TextStyle(fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp)
        copy(
            displayLarge = displayLarge.merge(sharp),
            headlineLarge = headlineLarge.merge(sharp),
            titleLarge = titleLarge.merge(sharp),
            labelLarge = labelLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
        )
    }
}

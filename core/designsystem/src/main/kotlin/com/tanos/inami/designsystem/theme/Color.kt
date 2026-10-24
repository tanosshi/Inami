package com.tanos.inami.designsystem.theme

import androidx.compose.ui.graphics.Color

internal object InamiPalette {
    val BrandSeed = Color(0xFF6750A4)

    val BrandPrimaryLight = Color(0xFF6750A4)
    val BrandSecondaryLight = Color(0xFF625B71)
    val BrandTertiaryLight = Color(0xFF7D5260)

    val BrandPrimaryDark = Color(0xFFD0BCFF)
    val BrandSecondaryDark = Color(0xFFCCC2DC)
    val BrandTertiaryDark = Color(0xFFEFB8C8)

    val ClassicRed = Color(0xFFFF0033)
    val ClassicDarkSurface = Color(0xFF0F0F0F)
    val ClassicDarkSurfaceContainer = Color(0xFF212121)

    val PlayfulPink = Color(0xFFFF4D9D)
    val PlayfulPurple = Color(0xFF9C4DFF)

    val ImmersingGreen = Color(0xFF1DB954)
    val ImmersingDarkSurface = Color(0xFF121212)
    val ImmersingDarkSurfaceContainer = Color(0xFF181818)

    val SharpAccent = Color(0xFF4DD0E1)
    val SharpBlack = Color(0xFF000000)
    val SharpSurfaceContainer = Color(0xFF101012)

    val DiscodAccent = Color(0xFFC9A7D4)
    val DiscodBlack = Color(0xFF000000)
    val DiscodSurfaceContainer = Color(0xFF1A1A1C)
}

internal fun Color.toArgbLong(): Long = (this.value shr 32).toLong() and 0xFFFFFFFFL

package com.tanos.inami.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

val LocalThemePreset = staticCompositionLocalOf { ThemePresets.default }

val LocalPlayerCoverTint = androidx.compose.runtime.compositionLocalOf { 0f }

val LocalUntintedColorScheme = androidx.compose.runtime.compositionLocalOf<androidx.compose.material3.ColorScheme?> { null }

object InamiTheme {
    val colorScheme: ColorScheme
        @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme

    val typography: Typography
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography

    val shapes: Shapes
        @Composable @ReadOnlyComposable get() = MaterialTheme.shapes

    val preset: ResolvedThemePreset
        @Composable @ReadOnlyComposable get() = LocalThemePreset.current

    val fontFamilyId: String?
        @Composable @ReadOnlyComposable get() = LocalThemePreset.current.fontFamilyId

    val iconPackId: String?
        @Composable @ReadOnlyComposable get() = LocalThemePreset.current.iconPackId
}

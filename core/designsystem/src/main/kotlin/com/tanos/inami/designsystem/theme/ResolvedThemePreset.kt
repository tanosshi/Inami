package com.tanos.inami.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import com.tanos.inami.model.ThemePresetId

@Immutable
data class ResolvedThemePreset(
    val id: ThemePresetId,
    val name: String,
    val isBuiltIn: Boolean,
    val seedColor: Long?,
    val lightScheme: ColorScheme,
    val darkScheme: ColorScheme,
    val typography: Typography,
    val shapes: Shapes,
    val fontFamilyId: String? = null,
    val iconPackId: String? = null,
) {
    fun scheme(dark: Boolean): ColorScheme = if (dark) darkScheme else lightScheme
}

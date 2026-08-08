package com.tanos.inami.designsystem

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.tanos.inami.designsystem.theme.LocalThemePreset
import com.tanos.inami.designsystem.theme.ResolvedThemePreset
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.model.UiPreset

@Composable
fun InamiTheme(
    settings: AppSettings,
    presets: Map<ThemePresetId, ResolvedThemePreset> = ThemePresets.builtIns,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val preset = presets[settings.themePresetId] ?: ThemePresets.default
    val hapticController = rememberHapticController()
    SideEffect {
        hapticController.enabled = settings.expressiveVibrationsEnabled
    }
    InamiTheme(
        preset = preset,
        darkTheme = darkTheme,
        useDynamicColor = settings.useDynamicColor,
        customSeedColor = settings.customSeedColor,
        amoledDark = settings.amoledDark,
        cornerRadiusDp = settings.cornerRadiusDp,
        typographyOverride = typographyFor(settings.appFont, settings.uiPreset, preset.typography),
        hapticController = hapticController,
        content = content,
    )
}

val isDynamicColorSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        !Build.MANUFACTURER.equals("samsung", ignoreCase = true)

private fun shapesFromRadius(radiusDp: Int): Shapes {
    val r = radiusDp.coerceIn(0, 48).dp
    return Shapes(
        extraSmall = RoundedCornerShape(r * 0.25f),
        small = RoundedCornerShape(r * 0.5f),
        medium = RoundedCornerShape(r),
        large = RoundedCornerShape(r * 1.25f),
        extraLarge = RoundedCornerShape(r * 1.75f),
    )
}

@Composable
fun InamiTheme(
    preset: ResolvedThemePreset,
    darkTheme: Boolean = isSystemInDarkTheme(),
    useDynamicColor: Boolean = true,
    customSeedColor: Long? = null,
    amoledDark: Boolean = false,
    cornerRadiusDp: Int? = null,
    typographyOverride: Typography? = null,
    hapticController: HapticController = rememberHapticController(),
    content: @Composable () -> Unit,
) {
    val wantDynamic = useDynamicColor && preset.seedColor == null && isDynamicColorSupported

    val context = LocalContext.current
    val baseScheme: ColorScheme = if (customSeedColor != null) {
        ThemePresets.schemeFromSeed(customSeedColor, dark = darkTheme)
    } else if (wantDynamic) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        preset.scheme(darkTheme)
    }

    val colorScheme: ColorScheme =
        if (darkTheme && amoledDark) ThemePresets.toAmoled(baseScheme) else baseScheme

    ApplySystemBarIcons(darkTheme)

    CompositionLocalProvider(
        LocalThemePreset provides preset,
        LocalHapticController provides hapticController,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typographyOverride ?: preset.typography,
            shapes = cornerRadiusDp?.let(::shapesFromRadius) ?: preset.shapes,
            content = content,
        )
    }
}

@Composable
fun InamiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) = InamiTheme(
    preset = ThemePresets.default,
    darkTheme = darkTheme,
    useDynamicColor = dynamicColor,
    content = content,
)

private val AvenirNextFamily = FontFamily(
    Font(R.font.spotify_avenir_next_demi_bold, FontWeight.Normal),
    Font(R.font.spotify_avenir_next_demi_bold, FontWeight.Medium),
    Font(R.font.spotify_avenir_next_demi_bold, FontWeight.SemiBold),
    Font(R.font.spotify_avenir_next_bold, FontWeight.Bold),
)
private val CircularFamily = FontFamily(
    Font(R.font.circular_std_book, FontWeight.Normal),
    Font(R.font.circular_std_book, FontWeight.Medium),
    Font(R.font.circular_std_bold, FontWeight.SemiBold),
    Font(R.font.circular_std_bold, FontWeight.Bold),
)
private val YouTubeFamily = FontFamily(
    Font(R.font.ytm_roboto_regular, FontWeight.Normal),
    Font(R.font.ytm_roboto_medium, FontWeight.Medium),
    Font(R.font.ytm_roboto_bold, FontWeight.Bold),
)
private val GoogleSansFamily = FontFamily(
    Font(R.font.google_sans_regular, FontWeight.Normal),
    Font(R.font.google_sans_medium, FontWeight.Medium),
    Font(R.font.google_sans_bold, FontWeight.SemiBold),
    Font(R.font.google_sans_bold, FontWeight.Bold),
)
private val SamsungFamily = FontFamily(
    Font(R.font.variable_one_ui_sans, FontWeight.Normal),
)

fun appFontFamily(font: AppFont, uiPreset: UiPreset = UiPreset.DEFAULT): FontFamily = when (font) {
    AppFont.SYSTEM -> FontFamily.Default
    AppFont.DEFAULT_SANS -> FontFamily.SansSerif
    AppFont.GOOGLE_SANS -> GoogleSansFamily
    AppFont.SPOTIFY_AVENIR_NEXT -> AvenirNextFamily
    AppFont.SPOTIFY_CIRCULAR -> CircularFamily
    AppFont.YOUTUBE_ROBOTO -> YouTubeFamily
    AppFont.SAMSUNG_SANS -> SamsungFamily
    AppFont.AUTO -> when (uiPreset) {
        UiPreset.SPOTIFY -> CircularFamily
        UiPreset.YOUTUBE_MUSIC -> YouTubeFamily
        UiPreset.SAMSUNG_MUSIC -> SamsungFamily
        UiPreset.DEFAULT -> FontFamily.Default
    }
}

private fun typographyFor(font: AppFont, uiPreset: UiPreset, base: Typography): Typography {
    return base.withFontFamily(appFontFamily(font, uiPreset))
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

@Composable
private fun ApplySystemBarIcons(darkTheme: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val activity = view.context as? Activity ?: return
    SideEffect {
        val controller = WindowCompat.getInsetsController(activity.window, view)
        controller.isAppearanceLightStatusBars = !darkTheme
        controller.isAppearanceLightNavigationBars = !darkTheme
    }
}

package com.tanos.inami.designsystem

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.tanos.inami.designsystem.theme.LocalThemePreset
import com.tanos.inami.designsystem.theme.ResolvedThemePreset
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.designsystem.theme.animateColorScheme
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId

@Composable
fun InamiTheme(
    settings: AppSettings,
    presets: Map<ThemePresetId, ResolvedThemePreset> = ThemePresets.builtIns,
    applySystemBarIcons: Boolean = true,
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
    CompositionLocalProvider(LocalCustomFont provides settings.customFont) {
        InamiTheme(
            preset = preset,
            darkTheme = darkTheme,
            useDynamicColor = settings.useDynamicColor,
            customSeedColor = settings.customSeedColor,
            amoledDark = settings.amoledDark,
            cornerRadiusDp = settings.cornerRadiusDp,
            typographyOverride = inamiTypography(preset.typography, settings.appFont),
            hapticController = hapticController,
            animationSpeed = settings.animationSpeed,
            reducedMotion = rememberReducedMotion(settings.reduceMotion),
            applySystemBarIcons = applySystemBarIcons,
            content = content,
        )
    }
}

val isDynamicColorSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

private fun shapesFromRadius(radiusDp: Int): Shapes {
    val r = radiusDp.coerceIn(0, 48).dp
    val max = 48.dp
    fun scaled(factor: Float) = RoundedCornerShape((r * factor).coerceAtMost(max))
    return Shapes(
        extraSmall = scaled(0.25f),
        small = scaled(0.5f),
        medium = scaled(1f),
        large = scaled(1.25f),
        extraLarge = scaled(1.75f),
        largeIncreased = scaled(1.5f),
        extraLargeIncreased = scaled(2f),
        extraExtraLarge = scaled(3f),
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
    hapticController: InamiHapticFeedback = rememberInheritedHapticController(),
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    reducedMotion: Boolean = false,
    applySystemBarIcons: Boolean = true,
    content: @Composable () -> Unit,
) {
    val wantDynamic = useDynamicColor && preset.seedColor == null && isDynamicColorSupported

    val context = LocalContext.current
    val targetScheme: ColorScheme = remember(customSeedColor, wantDynamic, preset, darkTheme, amoledDark, context) {
        val baseScheme = if (customSeedColor != null) {
            ThemePresets.schemeFromSeed(customSeedColor, dark = darkTheme)
        } else if (wantDynamic) {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            preset.scheme(darkTheme)
        }
        if (darkTheme && amoledDark) ThemePresets.toAmoled(baseScheme) else baseScheme
    }
    val colorScheme = animateColorScheme(targetScheme, durationMillis = schemeTransitionMillis(animationSpeed))

    if (applySystemBarIcons) ApplySystemBarIcons(darkTheme)

    CompositionLocalProvider(
        LocalThemePreset provides preset,
        LocalHapticController provides hapticController,
        LocalAnimationSpeed provides animationSpeed,
        LocalReducedMotion provides reducedMotion,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = if (reducedMotion) MotionScheme.standard() else MotionScheme.expressive(),
            typography = typographyOverride ?: preset.typography,
            shapes = cornerRadiusDp?.let(::shapesFromRadius) ?: preset.shapes,
            content = content,
        )
    }
}

private fun schemeTransitionMillis(speed: AnimationSpeed): Int = when (speed) {
    AnimationSpeed.NONE -> 0
    AnimationSpeed.FAST -> 450
    AnimationSpeed.SLOW -> 700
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

/** A nested preset theme keeps the app's controller so the Expressive vibrations toggle still applies inside it. */
@Composable
private fun rememberInheritedHapticController(): InamiHapticFeedback {
    val inherited = LocalHapticController.current
    return if (inherited !== NoOpHapticFeedback) inherited else rememberHapticController()
}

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

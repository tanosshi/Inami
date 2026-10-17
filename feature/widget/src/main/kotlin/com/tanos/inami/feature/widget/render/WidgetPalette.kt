package com.tanos.inami.feature.widget.render

import android.content.Context
import android.os.Build
import android.util.LruCache
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider
import com.materialkolor.PaletteStyle
import com.tanos.inami.designsystem.theme.ThemePresets
import com.tanos.inami.feature.widget.model.ColorSource
import com.tanos.inami.feature.widget.model.ContainerTone
import com.tanos.inami.feature.widget.model.PaletteMode
import com.tanos.inami.feature.widget.model.ThemeChoice
import com.tanos.inami.feature.widget.model.WidgetColorConfig

data class WidgetTones(
    val container: Int,
    val onContainer: Int,
    val onContainerVariant: Int,
    val accent: Int,
    val onAccent: Int,
    val tonal: Int,
    val onTonal: Int,
    val track: Int,
    val accentSoft: Int,
) {
    val isDark: Boolean get() = ColorUtils.calculateLuminance(container) < 0.4
}

/** Day and night roles; every Glance color is a day/night pair so the launcher switches instantly. */
data class WidgetColors(val day: WidgetTones, val night: WidgetTones) {
    fun provider(alpha: Float = 1f, role: (WidgetTones) -> Int): ColorProvider =
        ColorProvider(day = role(day).faded(alpha), night = role(night).faded(alpha))

    private fun Int.faded(alpha: Float): Color = Color(this).let { it.copy(alpha = it.alpha * alpha) }

    val container: ColorProvider get() = provider { it.container }
    val onContainer: ColorProvider get() = provider { it.onContainer }
    val onContainerVariant: ColorProvider get() = provider { it.onContainerVariant }
    val accent: ColorProvider get() = provider { it.accent }
    val onAccent: ColorProvider get() = provider { it.onAccent }
    val tonal: ColorProvider get() = provider { it.tonal }
    val onTonal: ColorProvider get() = provider { it.onTonal }
    val track: ColorProvider get() = provider { it.track }

    fun current(night: Boolean): WidgetTones = if (night) this.night else day
}

object WidgetPalette {
    private val cache = LruCache<String, WidgetColors>(32)

    fun resolve(context: Context, config: WidgetColorConfig, artSeed: Long?): WidgetColors {
        val systemKey = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getColor(android.R.color.system_accent1_500) else 0
        val key = "$config|$artSeed|$systemKey"
        cache[key]?.let { return it }
        val (light, dark) = schemes(context, config, artSeed)
        val day = tones(light, config)
        val night = tones(dark, config)
        val colors = when (config.theme) {
            ThemeChoice.SYSTEM -> WidgetColors(day, night)
            ThemeChoice.LIGHT -> WidgetColors(day, day)
            ThemeChoice.DARK -> WidgetColors(night, night)
        }
        cache.put(key, colors)
        return colors
    }

    private fun schemes(context: Context, config: WidgetColorConfig, artSeed: Long?): Pair<ColorScheme, ColorScheme> {
        val seed = when (config.source) {
            ColorSource.SYSTEM -> null
            ColorSource.ARTWORK -> artSeed
            ColorSource.CUSTOM -> config.seed
            ColorSource.MONOCHROME -> config.seed
        }
        if (seed == null) return systemSchemes(context)
        val style = if (config.source == ColorSource.MONOCHROME) PaletteStyle.Monochrome else config.palette.style()
        return ThemePresets.schemeFromSeed(seed, dark = false, style = style) to ThemePresets.schemeFromSeed(seed, dark = true, style = style)
    }

    private fun systemSchemes(context: Context): Pair<ColorScheme, ColorScheme> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            dynamicLightColorScheme(context) to dynamicDarkColorScheme(context)
        } else {
            ThemePresets.brandLight to ThemePresets.brandDark
        }

    private fun tones(scheme: ColorScheme, config: WidgetColorConfig): WidgetTones {
        val (container, onContainer) = when (config.container) {
            ContainerTone.SURFACE -> scheme.surfaceContainerHigh to scheme.onSurface
            ContainerTone.TONAL -> scheme.secondaryContainer to scheme.onSecondaryContainer
            ContainerTone.PRIMARY -> scheme.primaryContainer to scheme.onPrimaryContainer
            ContainerTone.TERTIARY -> scheme.tertiaryContainer to scheme.onTertiaryContainer
            ContainerTone.VIVID -> scheme.primary to scheme.onPrimary
            ContainerTone.INVERSE -> scheme.inverseSurface to scheme.inverseOnSurface
        }
        val (accent, onAccent) = when (config.container) {
            ContainerTone.VIVID -> scheme.onPrimary to scheme.primary
            ContainerTone.INVERSE -> scheme.inversePrimary to scheme.onPrimaryContainer
            ContainerTone.PRIMARY -> scheme.primary to scheme.onPrimary
            else -> scheme.primary to scheme.onPrimary
        }
        val base = container.toArgb()
        val text = config.textOverride?.toInt() ?: onContainer.toArgb()
        val background = config.backgroundOverride?.toInt() ?: base
        val accentColor = config.accentOverride?.toInt() ?: accent.toArgb()
        val buttons = config.buttonOverride?.toInt() ?: ColorUtils.blendARGB(background, text, 0.12f)
        return WidgetTones(
            container = background,
            onContainer = text,
            onContainerVariant = ColorUtils.setAlphaComponent(text, 0xC0),
            accent = accentColor,
            onAccent = if (config.accentOverride != null) readableOn(accentColor) else onAccent.toArgb(),
            tonal = buttons,
            onTonal = if (config.buttonOverride != null) readableOn(buttons) else text,
            track = ColorUtils.setAlphaComponent(text, 0x40),
            accentSoft = ColorUtils.blendARGB(background, accentColor, 0.32f),
        )
    }

    fun readableOn(color: Int): Int =
        if (ColorUtils.calculateLuminance(color) > 0.45) 0xFF1B1B1F.toInt() else 0xFFFFFFFF.toInt()

    private fun PaletteMode.style(): PaletteStyle = when (this) {
        PaletteMode.TONAL_SPOT -> PaletteStyle.TonalSpot
        PaletteMode.VIBRANT -> PaletteStyle.Vibrant
        PaletteMode.EXPRESSIVE -> PaletteStyle.Expressive
        PaletteMode.FIDELITY -> PaletteStyle.Fidelity
        PaletteMode.CONTENT -> PaletteStyle.Content
        PaletteMode.RAINBOW -> PaletteStyle.Rainbow
        PaletteMode.FRUIT_SALAD -> PaletteStyle.FruitSalad
        PaletteMode.NEUTRAL -> PaletteStyle.Neutral
    }
}

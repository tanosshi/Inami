package com.tanos.inami.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.tanos.inami.model.ThemePreset
import com.tanos.inami.model.ThemePresetId

object ThemePresets {

    val brandLight: ColorScheme = lightColorScheme(
        primary = InamiPalette.BrandPrimaryLight,
        secondary = InamiPalette.BrandSecondaryLight,
        tertiary = InamiPalette.BrandTertiaryLight,
    )

    val brandDark: ColorScheme = darkColorScheme(
        primary = InamiPalette.BrandPrimaryDark,
        secondary = InamiPalette.BrandSecondaryDark,
        tertiary = InamiPalette.BrandTertiaryDark,
    )

    private fun seedScheme(seed: Color, dark: Boolean, style: PaletteStyle): ColorScheme =
        dynamicColorScheme(
            seedColor = seed,
            isDark = dark,
            isAmoled = false,
            neutralVariant = null,
            style = style,
        )

    private fun ColorScheme.withDarkSurfaces(
        base: Color,
        container: Color,
    ): ColorScheme = copy(
        background = base,
        surface = base,
        surfaceContainerLowest = base,
        surfaceContainerLow = lerp(base, container, 0.35f),
        surfaceContainer = lerp(base, container, 0.6f),
        surfaceContainerHigh = lerp(base, container, 0.85f),
        surfaceContainerHighest = container,
    )

    fun schemeFromSeed(seedColor: Long, dark: Boolean, style: PaletteStyle = PaletteStyle.TonalSpot): ColorScheme =
        seedScheme(Color(seedColor.toInt()), dark = dark, style = style)

    fun toCoverTinted(scheme: ColorScheme, dark: Boolean, strength: Float = 1f): ColorScheme {
        val tint = scheme.primary
        val fraction = (if (dark) 0.08f else 0.06f) * strength
        fun Color.tinted() = androidx.compose.ui.graphics.lerp(this, tint, fraction)
        return scheme.copy(
            background = scheme.background.tinted(),
            surface = scheme.surface.tinted(),
            surfaceDim = scheme.surfaceDim.tinted(),
            surfaceBright = scheme.surfaceBright.tinted(),
            surfaceContainerLowest = scheme.surfaceContainerLowest.tinted(),
            surfaceContainerLow = scheme.surfaceContainerLow.tinted(),
            surfaceContainer = scheme.surfaceContainer.tinted(),
            surfaceContainerHigh = scheme.surfaceContainerHigh.tinted(),
            surfaceContainerHighest = scheme.surfaceContainerHighest.tinted(),
        )
    }

    fun toAmoled(scheme: ColorScheme): ColorScheme {
        val black = Color.Black
        val tint = scheme.surfaceContainerHighest
        return scheme.copy(
            background = black,
            surface = black,
            surfaceDim = black,
            surfaceBright = amoledTone(tint, 0.14f),
            surfaceContainerLowest = black,
            surfaceContainerLow = black,
            surfaceContainer = amoledTone(tint, 0.07f),
            surfaceContainerHigh = amoledTone(tint, 0.10f),
            surfaceContainerHighest = amoledTone(tint, 0.14f),
        )
    }

    private fun amoledTone(tint: Color, lightness: Float): Color {
        val max = maxOf(tint.red, tint.green, tint.blue)
        val min = minOf(tint.red, tint.green, tint.blue)
        val delta = max - min
        if (delta == 0f) return Color.hsl(0f, 0f, lightness)
        val l = (max + min) / 2f
        val saturation = delta / (1f - kotlin.math.abs(2f * l - 1f))
        val hue = when (max) {
            tint.red -> 60f * (((tint.green - tint.blue) / delta) % 6f)
            tint.green -> 60f * (((tint.blue - tint.red) / delta) + 2f)
            else -> 60f * (((tint.red - tint.green) / delta) + 4f)
        }
        return Color.hsl((hue + 360f) % 360f, saturation.coerceIn(0f, AmoledMaxSaturation), lightness)
    }

    private const val AmoledMaxSaturation = 0.35f

    private val dynamic by lazy {
        ResolvedThemePreset(
            id = ThemePresetId.DYNAMIC,
            name = "Material You",
            isBuiltIn = true,
            seedColor = null,
            lightScheme = brandLight, // fallback when dynamic color is unavailable
            darkScheme = brandDark,
            typography = InamiType.Default,
            shapes = InamiShapes.Default,
        )
    }

    private val classic by lazy {
        ResolvedThemePreset(
            id = ThemePresetId.CLASSIC,
            name = "Warm Pink",
            isBuiltIn = true,
            seedColor = InamiPalette.ClassicRed.toArgbLong(),
            lightScheme = seedScheme(InamiPalette.ClassicRed, dark = false, style = PaletteStyle.Vibrant),
            darkScheme = seedScheme(InamiPalette.ClassicRed, dark = true, style = PaletteStyle.Vibrant)
                .withDarkSurfaces(InamiPalette.ClassicDarkSurface, InamiPalette.ClassicDarkSurfaceContainer),
            typography = InamiType.YouTubeMusic,
            shapes = InamiShapes.Rounded,
        )
    }

    private val playfulPink by lazy {
        ResolvedThemePreset(
            id = ThemePresetId.PLAYFUL_PINK,
            name = "Hot Pink",
            isBuiltIn = true,
            seedColor = InamiPalette.PlayfulPink.toArgbLong(),
            lightScheme = seedScheme(InamiPalette.PlayfulPink, dark = false, style = PaletteStyle.Expressive),
            darkScheme = seedScheme(InamiPalette.PlayfulPink, dark = true, style = PaletteStyle.Expressive),
            typography = InamiType.PlayfulPink,
            shapes = InamiShapes.Pill,
        )
    }

    private val sharpDark by lazy {
        ResolvedThemePreset(
            id = ThemePresetId.SHARP_DARK,
            name = "Sharp Dark",
            isBuiltIn = true,
            seedColor = InamiPalette.SharpAccent.toArgbLong(),
            // ThemeMode.LIGHT never produces an unreadable surface.
            lightScheme = seedScheme(InamiPalette.SharpAccent, dark = false, style = PaletteStyle.Monochrome),
            darkScheme = seedScheme(InamiPalette.SharpAccent, dark = true, style = PaletteStyle.Monochrome)
                .withDarkSurfaces(InamiPalette.SharpBlack, InamiPalette.SharpSurfaceContainer),
            typography = InamiType.SharpDark,
            shapes = InamiShapes.Sharp,
        )
    }

    private val discod by lazy {
        ResolvedThemePreset(
            id = ThemePresetId.DISCOD,
            name = "Blueish",
            isBuiltIn = true,
            seedColor = InamiPalette.DiscodAccent.toArgbLong(),
            lightScheme = seedScheme(InamiPalette.DiscodAccent, dark = false, style = PaletteStyle.Vibrant),
            darkScheme = seedScheme(InamiPalette.DiscodAccent, dark = true, style = PaletteStyle.Vibrant)
                .withDarkSurfaces(InamiPalette.DiscodBlack, InamiPalette.DiscodSurfaceContainer),
            typography = InamiType.SharpDark,
            shapes = InamiShapes.Sharp,
        )
    }

    val builtIns: Map<ThemePresetId, ResolvedThemePreset> by lazy {
        linkedMapOf(
            ThemePresetId.DYNAMIC to dynamic,
            ThemePresetId.CLASSIC to classic,
            ThemePresetId.PLAYFUL_PINK to playfulPink,
            ThemePresetId.SHARP_DARK to sharpDark,
            ThemePresetId.DISCOD to discod,
        )
    }

    val all: List<ResolvedThemePreset> by lazy { builtIns.values.toList() }

    /** The Material You / dynamic preset; the safe default fallback everywhere. */
    val default: ResolvedThemePreset get() = dynamic

    fun builtIn(id: ThemePresetId): ResolvedThemePreset = builtIns[id] ?: default

    fun resolve(preset: ThemePreset): ResolvedThemePreset {
        if (preset.isBuiltIn) return builtIn(preset.id)
        val seed = preset.seedColor ?: return default
        return resolveFromSeed(
            id = preset.id,
            name = preset.name,
            seedColor = seed,
            fontFamilyId = preset.fontFamilyId,
            iconPackId = preset.iconPackId,
        )
    }

    fun resolveFromSeed(
        id: ThemePresetId,
        name: String,
        seedColor: Long,
        style: PaletteStyle = PaletteStyle.TonalSpot,
        typography: Typography = InamiType.Default,
        shapes: Shapes = InamiShapes.Default,
        fontFamilyId: String? = null,
        iconPackId: String? = null,
    ): ResolvedThemePreset {
        val seed = Color(seedColor.toInt())
        return ResolvedThemePreset(
            id = id,
            name = name,
            isBuiltIn = false,
            seedColor = seedColor,
            lightScheme = seedScheme(seed, dark = false, style = style),
            darkScheme = seedScheme(seed, dark = true, style = style),
            typography = typography,
            shapes = shapes,
            fontFamilyId = fontFamilyId,
            iconPackId = iconPackId,
        )
    }
}

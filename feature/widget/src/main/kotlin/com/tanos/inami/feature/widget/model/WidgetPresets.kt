package com.tanos.inami.feature.widget.model

object WidgetPresets {
    private const val BUILT_IN_PREFIX = "builtin:"

    fun isBuiltIn(id: String): Boolean = id.startsWith(BUILT_IN_PREFIX)

    fun defaultFor(layout: WidgetLayout): WidgetStyle = base(layout).copy(
        id = BUILT_IN_PREFIX + layout.name.lowercase(),
        name = layout.title,
    )

    val all: List<WidgetStyle> by lazy {
        WidgetLayout.entries.map(::defaultFor) + extras
    }

    fun find(id: String): WidgetStyle? = all.firstOrNull { it.id == id }

    fun forFamily(family: WidgetFamily): List<WidgetStyle> =
        all.sortedBy { if (it.layout.family == family) 0 else 1 }

    private fun base(layout: WidgetLayout): WidgetStyle {
        val style = WidgetStyle(layout = layout, hidden = layout.defaultHidden)
        return when (layout) {
            WidgetLayout.PIXEL -> style.copy(
                background = WidgetBackground.ARTWORK_BLUR,
                artworkDim = 45,
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, container = ContainerTone.TONAL),
                progressStyle = ProgressStyle.WAVY,
                titleSizeSp = 18,
            )
            WidgetLayout.EXPRESSIVE -> style.copy(
                colors = WidgetColorConfig(theme = ThemeChoice.DARK, container = ContainerTone.SURFACE),
                artShape = ArtShape.FLOWER,
                titleSizeSp = 28,
                titleMaxLines = 3,
                progressStyle = ProgressStyle.THICK,
                buttonShape = ButtonShape.ROUNDED,
            )
            WidgetLayout.NOW_PLAYING -> style.copy(
                background = WidgetBackground.ARTWORK_BLUR,
                artworkDim = 70,
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, theme = ThemeChoice.DARK, container = ContainerTone.SURFACE),
                artCornerDp = 14,
                buttonShape = ButtonShape.CIRCLE,
                buttonEmphasis = ButtonEmphasis.SOFT,
                label = "NOW PLAYING",
                titleSizeSp = 17,
                font = WidgetFont.SYSTEM,
            )
            WidgetLayout.GLASS -> style.copy(
                background = WidgetBackground.ARTWORK_BLUR,
                artworkDim = 60,
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, theme = ThemeChoice.DARK, container = ContainerTone.SURFACE),
                artCornerDp = 14,
                buttonEmphasis = ButtonEmphasis.PLAIN,
                titleMaxLines = 1,
                progressStyle = ProgressStyle.THICK,
                font = WidgetFont.SYSTEM,
            )
            WidgetLayout.HISTORY -> style.copy(
                background = WidgetBackground.TINTED_ARTWORK,
                artworkDim = 55,
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, theme = ThemeChoice.DARK, container = ContainerTone.VIVID),
                buttonShape = ButtonShape.CIRCLE,
                buttonEmphasis = ButtonEmphasis.SOFT,
                titleMaxLines = 1,
                titleSizeSp = 20,
            )
            WidgetLayout.TILT -> style.copy(
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, container = ContainerTone.TONAL),
                background = WidgetBackground.TRANSPARENT,
                titleMaxLines = 3,
            )
            WidgetLayout.LYRICS -> style.copy(
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, container = ContainerTone.TONAL),
                centerText = true,
                titleSizeSp = 20,
            )
            WidgetLayout.DISC -> style.copy(
                background = WidgetBackground.TRANSPARENT,
                artShape = ArtShape.CIRCLE,
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, container = ContainerTone.TONAL),
            )
            WidgetLayout.CARD -> style.copy(
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, container = ContainerTone.SURFACE),
                titleSizeSp = 16,
                titleMaxLines = 3,
            )
            WidgetLayout.SQUARE -> style.copy(
                background = WidgetBackground.ARTWORK_BLUR,
                artworkDim = 40,
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, theme = ThemeChoice.DARK, container = ContainerTone.TONAL),
                titleMaxLines = 2,
            )
            WidgetLayout.MINI -> style.copy(
                colors = WidgetColorConfig(container = ContainerTone.SURFACE),
                buttonShape = ButtonShape.CIRCLE,
                buttonEmphasis = ButtonEmphasis.TONAL,
                titleSizeSp = 20,
                boldTitle = false,
            )
            WidgetLayout.VINYL -> style.copy(
                background = WidgetBackground.TRANSPARENT,
                artShape = ArtShape.CIRCLE,
                spin = true,
                spinSpeed = SpinSpeed.NORMAL,
                colors = WidgetColorConfig(source = ColorSource.ARTWORK),
            )
            WidgetLayout.POSTER -> style.copy(
                background = WidgetBackground.ARTWORK,
                artworkDim = 30,
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, theme = ThemeChoice.DARK, container = ContainerTone.SURFACE),
                buttonEmphasis = ButtonEmphasis.SOFT,
            )
            WidgetLayout.STRIP -> style.copy(
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, container = ContainerTone.TONAL),
                artShape = ArtShape.PILL,
                buttonShape = ButtonShape.CIRCLE,
                buttonEmphasis = ButtonEmphasis.TONAL,
                cornerRadiusDp = 40,
            )
            WidgetLayout.BAR -> style.copy(
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, container = ContainerTone.TONAL),
                cornerRadiusDp = 40,
                titleSizeSp = 15,
                titleMaxLines = 1,
                boldTitle = false,
            )
            WidgetLayout.COMPACT -> style.copy(
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, container = ContainerTone.TONAL),
                titleMaxLines = 2,
                titleSizeSp = 16,
                buttonEmphasis = ButtonEmphasis.FILLED,
            )
            WidgetLayout.BUBBLE -> style.copy(
                background = WidgetBackground.TRANSPARENT,
                artShape = ArtShape.CIRCLE,
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, container = ContainerTone.SURFACE),
                titleSizeSp = 15,
                titleMaxLines = 1,
                boldTitle = false,
            )
            WidgetLayout.SPLIT -> style.copy(
                background = WidgetBackground.TRANSPARENT,
                artShape = ArtShape.PILL,
                buttonShape = ButtonShape.SQUIRCLE,
                buttonEmphasis = ButtonEmphasis.TONAL,
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, container = ContainerTone.SURFACE),
                titleSizeSp = 15,
                titleMaxLines = 1,
                boldTitle = false,
            )
            WidgetLayout.PILL -> style.copy(
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, container = ContainerTone.TONAL),
                artShape = ArtShape.CIRCLE,
                buttonShape = ButtonShape.CIRCLE,
                cornerRadiusDp = 40,
                paddingDp = 8,
            )
            WidgetLayout.QUEUE -> style.copy(
                colors = WidgetColorConfig(source = ColorSource.ARTWORK, container = ContainerTone.SURFACE),
                titleMaxLines = 1,
            )
        }
    }

    private fun extra(id: String, name: String, style: WidgetStyle) = style.copy(id = BUILT_IN_PREFIX + id, name = name)

    private fun seeded(seed: Long, theme: ThemeChoice = ThemeChoice.LIGHT, tone: ContainerTone = ContainerTone.TONAL) =
        WidgetColorConfig(source = ColorSource.CUSTOM, seed = seed, theme = theme, container = tone)

    private val extras: List<WidgetStyle> = listOf(
        extra("oto_rose", "Oto Rose", base(WidgetLayout.EXPRESSIVE).copy(
            colors = seeded(0xFFD33A4A, ThemeChoice.DARK, ContainerTone.SURFACE),
            artShape = ArtShape.FLOWER,
        )),
        extra("oto_mint", "Oto Mint", base(WidgetLayout.EXPRESSIVE).copy(
            colors = seeded(0xFF8FD18A, ThemeChoice.DARK, ContainerTone.SURFACE),
            artShape = ArtShape.SOFT_BURST,
        )),
        extra("pixel_ocean", "Swim Good", base(WidgetLayout.PIXEL).copy(
            colors = seeded(0xFF5E9BA8, ThemeChoice.LIGHT, ContainerTone.TONAL),
        )),
        extra("now_playing_solid", "Solid Now Playing", base(WidgetLayout.NOW_PLAYING).copy(
            background = WidgetBackground.SOLID,
            colors = seeded(0xFF1DB954, ThemeChoice.DARK, ContainerTone.VIVID),
        )),
        extra("glass_light", "Daylight Glass", base(WidgetLayout.GLASS).copy(
            colors = WidgetColorConfig(source = ColorSource.ARTWORK, theme = ThemeChoice.LIGHT, container = ContainerTone.SURFACE),
            artworkDim = 70,
        )),
        extra("history_violet", "Ultraviolet History", base(WidgetLayout.HISTORY).copy(
            colors = seeded(0xFFB026FF, ThemeChoice.DARK, ContainerTone.VIVID),
        )),
        extra("peach_strip", "Peach Strip", base(WidgetLayout.STRIP).copy(
            colors = seeded(0xFFF2A07B, ThemeChoice.LIGHT, ContainerTone.TONAL),
        )),
        extra("peach_compact", "Peach Compact", base(WidgetLayout.COMPACT).copy(
            colors = seeded(0xFFF2A07B, ThemeChoice.LIGHT, ContainerTone.TONAL),
            hidden = emptySet(),
        )),
        extra("ghibli_bar", "Meadow Bar", base(WidgetLayout.BAR).copy(
            colors = seeded(0xFFE59866, ThemeChoice.LIGHT, ContainerTone.SURFACE),
        )),
        extra("ghibli_disc", "Meadow Disc", base(WidgetLayout.DISC).copy(
            colors = seeded(0xFFF4D58D, ThemeChoice.LIGHT, ContainerTone.TONAL),
            buttonShape = ButtonShape.SQUIRCLE,
        )),
        extra("scallop_disc", "Scalloped Disc", base(WidgetLayout.DISC).copy(
            artShape = ArtShape.COOKIE_12,
            buttonShape = ButtonShape.COOKIE_9,
            spin = true,
            spinSpeed = SpinSpeed.SLOW,
            colors = seeded(0xFF2EC4B6, ThemeChoice.DARK, ContainerTone.VIVID),
        )),
        extra("teal_strip", "Teal Scallops", base(WidgetLayout.STRIP).copy(
            buttonShape = ButtonShape.COOKIE_9,
            buttonEmphasis = ButtonEmphasis.FILLED,
            colors = seeded(0xFF2EC4B6, ThemeChoice.DARK, ContainerTone.SURFACE),
        )),
        extra("lavender_mini", "Lavender Mini", base(WidgetLayout.MINI).copy(
            colors = seeded(0xFFB39DDB, ThemeChoice.LIGHT, ContainerTone.SURFACE),
        )),
        extra("midnight_queue", "Midnight Queue", base(WidgetLayout.QUEUE).copy(
            colors = seeded(0xFF3F51B5, ThemeChoice.DARK, ContainerTone.SURFACE),
        )),
        extra("glass_vinyl", "Turntable", base(WidgetLayout.VINYL).copy(
            spinSpeed = SpinSpeed.SLOW,
            colors = WidgetColorConfig(source = ColorSource.MONOCHROME, theme = ThemeChoice.DARK),
        )),
    )
}

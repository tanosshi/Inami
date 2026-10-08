package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
data class PlayerStyle(
    val backdrop: PlayerBackdrop = PlayerBackdrop.THEME,
    val coverStyle: PlayerCoverStyle = PlayerCoverStyle.CARD,
    val coverFadePercent: Int = DEFAULT_COVER_FADE_PERCENT,
    val blurPercent: Int = DEFAULT_BLUR_PERCENT,
    val dimPercent: Int = DEFAULT_DIM_PERCENT,
    val animatedBackdrop: Boolean = false,
    val controlStyle: PlayerControlStyle = PlayerControlStyle.MATERIAL,
    val playButtonStyle: PlayButtonStyle = PlayButtonStyle.SHAPE,
    val transportIcons: TransportIconStyle = TransportIconStyle.SKIP,
    val header: PlayerHeaderStyle = PlayerHeaderStyle.NONE,
    val overflowPosition: PlayerOverflowPosition = PlayerOverflowPosition.TOP_BAR,
    val titleSize: PlayerTitleSize = PlayerTitleSize.REGULAR,
    val marqueeTitle: Boolean = false,
    val showVolumeSlider: Boolean = false,
    val qualityBadge: QualityBadgeStyle = QualityBadgeStyle.HIDDEN,
    val qualityBadgePosition: QualityBadgePosition = QualityBadgePosition.UNDER_PROGRESS,
    val remainingTime: Boolean = false,
    val showOutputDevice: Boolean = false,
    val lyricLinePosition: LyricLinePosition = LyricLinePosition.ABOVE_TITLE,
) {
    val immersive: Boolean get() = backdrop != PlayerBackdrop.THEME

    val needsPalette: Boolean get() = backdrop != PlayerBackdrop.THEME
}

@Serializable
enum class LyricLinePosition {
    ABOVE_TITLE,
    ABOVE_PROGRESS,
}

@Serializable
enum class PlayerBackdrop {
    THEME,

    MESH,

    BLUR,

    FLUID,
}

@Serializable
enum class PlayerCoverStyle {
    CARD,

    FULL_BLEED,
}

@Serializable
enum class PlayerControlStyle {
    MATERIAL,

    GLASS,

    PLAIN,
}

@Serializable
enum class PlayButtonStyle {
    SHAPE,

    PILL,

    CIRCLE,

    GLYPH,
}

@Serializable
enum class TransportIconStyle {
    SKIP,
    SEEK,
}

@Serializable
enum class PlayerHeaderStyle {
    NONE,

    NOW_PLAYING,

    PLAYING_FROM,
}

@Serializable
enum class PlayerOverflowPosition {
    TOP_BAR,
    TRACK_INFO,
    BOTTOM,
}

@Serializable
enum class PlayerTitleSize {
    COMPACT,
    REGULAR,
    LARGE,
}

@Serializable
enum class QualityBadgeStyle {
    HIDDEN,

    LOSSLESS,

    DETAILED,
}

@Serializable
enum class QualityBadgePosition {
    UNDER_PROGRESS,
    TRACK_INFO,
    BOTTOM,
}

const val DEFAULT_COVER_FADE_PERCENT = 35
const val DEFAULT_BLUR_PERCENT = 60
const val DEFAULT_DIM_PERCENT = 25
const val MAX_DIM_PERCENT = 80

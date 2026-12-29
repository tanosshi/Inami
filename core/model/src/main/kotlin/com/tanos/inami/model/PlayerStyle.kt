package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
data class PlayerStyle(
    val backdrop: PlayerBackdrop = PlayerBackdrop.THEME,
    val coverStyle: PlayerCoverStyle = PlayerCoverStyle.CARD,
    val coverShape: PlayerCoverShape = PlayerCoverShape.ROUNDED,
    /** Not for an edge-to-edge cover, which is part of the page. */
    val coverSpin: CoverSpin = CoverSpin(),
    val coverFadePercent: Int = DEFAULT_COVER_FADE_PERCENT,
    val blurPercent: Int = DEFAULT_BLUR_PERCENT,
    val dimPercent: Int = DEFAULT_DIM_PERCENT,
    val animatedBackdrop: Boolean = false,
    val controlStyle: PlayerControlStyle = PlayerControlStyle.MATERIAL,
    val playButtonStyle: PlayButtonStyle = PlayButtonStyle.SHAPE,
    val transportIcons: TransportIconStyle = TransportIconStyle.SKIP,
    val transportShape: TransportShape = TransportShape.STANDARD,
    val header: PlayerHeaderStyle = PlayerHeaderStyle.NONE,
    /** Header text size against the look's own, in percent. */
    val headerScalePercent: Int = DEFAULT_HEADER_SCALE_PERCENT,
    /** Header font weight in hundreds (1 thin … 9 black); 0 keeps the look's own weight. */
    val headerWeight: Int = 0,
    val overflowPosition: PlayerOverflowPosition = PlayerOverflowPosition.TOP_BAR,
    val titleSize: PlayerTitleSize = PlayerTitleSize.REGULAR,
    val marqueeTitle: Boolean = false,
    val showVolumeSlider: Boolean = false,
    val qualityBadge: QualityBadgeStyle = QualityBadgeStyle.HIDDEN,
    val qualityBadgePosition: QualityBadgePosition = QualityBadgePosition.UNDER_PROGRESS,
    val qualityBadgeLook: QualityBadgeLook = QualityBadgeLook.MATCH_BUTTONS,
    val qualityBadgeSource: Boolean = false,
    val remainingTime: Boolean = false,
    /** The seek bar's micro-transitions: rolling time digits and a bar that thickens under a drag. */
    val microTransitions: Boolean = true,
    val showOutputDevice: Boolean = true,
    val outputDevicePosition: OutputDevicePosition = OutputDevicePosition.BOTTOM_RIGHT,
    val outputDeviceLook: OutputDeviceLook = OutputDeviceLook.MATCH_BUTTONS,
    /** Show the output device only while another Inami device is nearby or playing here. */
    val outputDeviceOnlyWithDevices: Boolean = false,
    /** A changed speed or pitch is shown in the top bar, where a tap opens its sheet. */
    val showSpeedNote: Boolean = true,
    /** On a background of its own, instead of as bare text. */
    val speedNoteInPill: Boolean = true,
    val lyricLinePosition: LyricLinePosition = LyricLinePosition.ABOVE_TITLE,
    /** Bottom buttons stand apart with gaps and no shared background, instead of joined in one pill. */
    val separatedBottomActions: Boolean = false,
    val plainLayout: PlainPlayerLayout = PlainPlayerLayout.LEGACY,
    /** The solid-colour players; while one is chosen it replaces the layout of [controlStyle]. */
    val expressive: ExpressiveStyle = ExpressiveStyle(),
) {
    val isExpressive: Boolean get() = expressive.layout != ExpressiveLayout.NONE

    val immersive: Boolean get() = backdrop != PlayerBackdrop.THEME

    val needsPalette: Boolean get() = backdrop != PlayerBackdrop.THEME

    /** The tag's look at [position]; [QualityBadgeLook.MATCH_BUTTONS] follows the buttons the way skins always have. */
    fun resolvedQualityBadgeLook(position: QualityBadgePosition = qualityBadgePosition): QualityBadgeLook =
        if (qualityBadgeLook != QualityBadgeLook.MATCH_BUTTONS) {
            qualityBadgeLook
        } else {
            when (controlStyle) {
                PlayerControlStyle.MATERIAL -> QualityBadgeLook.CHIP
                PlayerControlStyle.GLASS ->
                    if (position == QualityBadgePosition.UNDER_PROGRESS) QualityBadgeLook.TEXT else QualityBadgeLook.GLASS
                PlayerControlStyle.PLAIN -> QualityBadgeLook.TEXT
            }
        }

    /**
     * The output device's look; [OutputDeviceLook.MATCH_BUTTONS] follows the layout: a chip on Material, a caption
     * on Poster, and on Desktop a button like the others (still [OutputDeviceLook.MATCH_BUTTONS]).
     */
    val resolvedOutputDeviceLook: OutputDeviceLook
        get() = if (outputDeviceLook != OutputDeviceLook.MATCH_BUTTONS) {
            outputDeviceLook
        } else {
            when (controlStyle) {
                PlayerControlStyle.MATERIAL -> OutputDeviceLook.CHIP
                PlayerControlStyle.GLASS -> OutputDeviceLook.TEXT
                PlayerControlStyle.PLAIN -> OutputDeviceLook.MATCH_BUTTONS
            }
        }
}

@Serializable
enum class OutputDevicePosition {
    TOP_BAR,
    /** In the middle of the top bar, under the header when one is shown. */
    CENTER_TOP_BAR,
    TRACK_INFO,
    UNDER_PROGRESS,
    BOTTOM,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    ;

    /** Somewhere in the row of buttons at the bottom: its middle, or one of its two ends. */
    val inBottomRow: Boolean get() = this == BOTTOM || this == BOTTOM_LEFT || this == BOTTOM_RIGHT
}

@Serializable
enum class PlainPlayerLayout {
    LEGACY,

    FROSTED_STACK,
}

@Serializable
enum class OutputDeviceLook {
    MATCH_BUTTONS,
    ICON,
    CHIP,
    GLASS,
    TEXT,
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

/** Outline of a card cover; an edge-to-edge cover always fills the width. */
@Serializable
enum class PlayerCoverShape {
    ROUNDED,
    SQUARE,
    CIRCLE,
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

    /** Replay/forward glyphs that jump the current song 10 seconds instead of changing tracks. */
    SEEK_10,
}

@Serializable
enum class TransportShape {
    STANDARD,

    /** Round skip buttons as tall as the play button. */
    LARGE,
}

@Serializable
enum class PlayerHeaderStyle {
    NONE,

    NOW_PLAYING,

    PLAYING_FROM,

    /** Only the name of what is playing (album, or artist when there is none), without a label. */
    NAME_ONLY,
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
enum class QualityBadgeLook {
    MATCH_BUTTONS,

    CHIP,

    GLASS,

    TEXT,
}

@Serializable
enum class QualityBadgePosition {
    UNDER_PROGRESS,
    TRACK_INFO,
    BOTTOM,
}

const val DEFAULT_COVER_FADE_PERCENT = 35
const val DEFAULT_HEADER_SCALE_PERCENT = 100
val HEADER_SCALE_RANGE = 70..170
val HEADER_WEIGHT_RANGE = 0..9
const val DEFAULT_BLUR_PERCENT = 60
const val DEFAULT_DIM_PERCENT = 25
const val MAX_DIM_PERCENT = 80

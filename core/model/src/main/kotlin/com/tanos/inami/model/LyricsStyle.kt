package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
data class LyricsStyle(
    val alignment: LyricsAlignment = LyricsAlignment.PRESET,
    val anchor: LyricsAnchor = LyricsAnchor.UPPER,
    val weight: LyricsWeight = LyricsWeight.PRESET,
    val spacing: LyricsSpacing = LyricsSpacing.REGULAR,
    val textColor: LyricsTextColor = LyricsTextColor.PLAYER,
    val customTextColor: Long? = null,
    val inactiveOpacityPercent: Int = DEFAULT_LYRICS_INACTIVE_OPACITY_PERCENT,
    val background: LyricsBackground = LyricsBackground.NONE,
    val backgroundOpacityPercent: Int = DEFAULT_LYRICS_BACKGROUND_OPACITY_PERCENT,
    val animation: LyricsAnimation = LyricsAnimation.PRESET,
    val growActiveLine: Boolean = false,
    val blurPassed: Boolean = true,
    val blurUpcoming: Boolean = true,
    val blurStrengthPercent: Int = DEFAULT_LYRICS_BLUR_STRENGTH_PERCENT,
    val blurReachLines: Int = DEFAULT_LYRICS_BLUR_REACH_LINES,
    val wordStyle: LyricsWordStyle = LyricsWordStyle.SWEEP,
    /** With no background behind them, how far the lyrics reach left past their usual edge, in dp. */
    val leftShiftDp: Int = DEFAULT_LYRICS_LEFT_SHIFT_DP,
) {
    fun normalized(): LyricsStyle = copy(
        inactiveOpacityPercent = inactiveOpacityPercent.coerceIn(
            LYRICS_INACTIVE_OPACITY_MIN_PERCENT,
            LYRICS_INACTIVE_OPACITY_MAX_PERCENT,
        ),
        backgroundOpacityPercent = backgroundOpacityPercent.coerceIn(0, 100),
        blurStrengthPercent = blurStrengthPercent.coerceIn(LYRICS_BLUR_STRENGTH_MIN_PERCENT, 100),
        blurReachLines = blurReachLines.coerceIn(LYRICS_BLUR_REACH_MIN_LINES, LYRICS_BLUR_REACH_MAX_LINES),
        leftShiftDp = leftShiftDp.coerceIn(0, LYRICS_LEFT_SHIFT_MAX_DP),
    )
}

@Serializable
enum class LyricsAlignment { PRESET, START, CENTER, END }

@Serializable
enum class LyricsAnchor(val fraction: Float) {
    TOP(0.1f),
    UPPER(0.28f),
    CENTER(0.42f),
}

@Serializable
enum class LyricsWeight { PRESET, REGULAR, MEDIUM, BOLD, BLACK }

@Serializable
enum class LyricsSpacing { COMPACT, REGULAR, RELAXED }

@Serializable
enum class LyricsTextColor { PLAYER, ACCENT, CUSTOM }

@Serializable
enum class LyricsBackground { PRESET, CARD, TINTED, NONE }

@Serializable
enum class LyricsAnimation { PRESET, SMOOTH, BOUNCY, SNAPPY, NONE }

/** How each word of a word-timed line comes alive as it is sung. */
@Serializable
enum class LyricsWordStyle {
    /** A soft edge fills the words in reading order. */
    SWEEP,

    /** Each word hops up and lands as it is sung. */
    BOUNCE,

    /** Each word swells a little and settles. */
    POP,

    /** Each word lights up with a soft halo. */
    GLOW,

    /** Each word fades in whole. */
    FADE,
}

const val LYRICS_LEFT_SHIFT_MAX_DP = 20
const val DEFAULT_LYRICS_LEFT_SHIFT_DP = 12

const val DEFAULT_LYRICS_INACTIVE_OPACITY_PERCENT = 45
const val LYRICS_INACTIVE_OPACITY_MIN_PERCENT = 10
const val LYRICS_INACTIVE_OPACITY_MAX_PERCENT = 90
const val DEFAULT_LYRICS_BACKGROUND_OPACITY_PERCENT = 82
const val DEFAULT_LYRICS_BLUR_STRENGTH_PERCENT = 45
const val LYRICS_BLUR_STRENGTH_MIN_PERCENT = 5
const val DEFAULT_LYRICS_BLUR_REACH_LINES = 3
const val LYRICS_BLUR_REACH_MIN_LINES = 1
const val LYRICS_BLUR_REACH_MAX_LINES = 8

const val LYRICS_TIMING_OFFSET_LIMIT_MS = 3_000
const val LYRICS_TIMING_OFFSET_STEP_MS = 50

fun normalizeLyricsTimingOffsetMs(offsetMs: Int): Int {
    val clamped = offsetMs.coerceIn(-LYRICS_TIMING_OFFSET_LIMIT_MS, LYRICS_TIMING_OFFSET_LIMIT_MS)
    return Math.round(clamped / LYRICS_TIMING_OFFSET_STEP_MS.toFloat()) * LYRICS_TIMING_OFFSET_STEP_MS
}

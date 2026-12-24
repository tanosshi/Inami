package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
data class FloatingLyricsSettings(
    val cardColor: Long? = null,
    val textColor: Long? = null,
    val font: AppFont = AppFont.AUTO,
    val fontSizeSp: Int = 14,
    val cornerRadiusDp: Int = 16,
    val paddingDp: Int = 12,
    val locked: Boolean = false,
    val lineCount: Int = 1,
    val animation: FloatingLyricAnimation = FloatingLyricAnimation.CAROUSEL,
    val opacityPercent: Int = 100,
    val noBackground: Boolean = false,
    val autoContrast: Boolean = false,
    val layout: FloatingLyricsLayout = FloatingLyricsLayout(),
) {
    fun normalized(): FloatingLyricsSettings = copy(
        fontSizeSp = fontSizeSp.coerceIn(FLOATING_LYRICS_FONT_SP),
        cornerRadiusDp = cornerRadiusDp.coerceIn(FLOATING_LYRICS_CORNER_DP),
        paddingDp = paddingDp.coerceIn(FLOATING_LYRICS_PADDING_DP),
        lineCount = lineCount.coerceIn(FLOATING_LYRICS_LINES),
        opacityPercent = opacityPercent.coerceIn(FLOATING_LYRICS_OPACITY_PERCENT),
        layout = layout.normalized(),
    )
}

/** Where the window docks and how the lines around the current one look. */
@Serializable
data class FloatingLyricsLayout(
    val side: FloatingLyricsSide = FloatingLyricsSide.CENTER,
    /**
     * Below [FLOATING_LYRICS_MIDDLE] this is the distance of the window's top edge from the top of the screen, above
     * it the distance of its bottom edge from the bottom, in thousandths of the height. A window that gains a line
     * therefore always grows towards the middle and never off the screen.
     */
    val verticalPermille: Int = 60,
    val edgeGapDp: Int = 12,
    val maxWidthPercent: Int = 85,
    val textAlign: FloatingLyricsTextAlign = FloatingLyricsTextAlign.AUTO,
    val otherLines: FloatingLyricsOtherLines = FloatingLyricsOtherLines.UPCOMING,
    val otherSizePercent: Int = 85,
    val otherOpacityPercent: Int = 60,
    val otherColor: Long? = null,
    val translation: FloatingLyricsTranslation = FloatingLyricsTranslation.OFF,
) {
    fun normalized(): FloatingLyricsLayout = copy(
        verticalPermille = verticalPermille.coerceIn(0, 1000),
        edgeGapDp = edgeGapDp.coerceIn(FLOATING_LYRICS_EDGE_GAP_DP),
        maxWidthPercent = maxWidthPercent.coerceIn(FLOATING_LYRICS_WIDTH_PERCENT),
        otherSizePercent = otherSizePercent.coerceIn(FLOATING_LYRICS_OTHER_SIZE_PERCENT),
        otherOpacityPercent = otherOpacityPercent.coerceIn(FLOATING_LYRICS_OTHER_OPACITY_PERCENT),
    )
}

const val FLOATING_LYRICS_MIDDLE = 500
val FLOATING_LYRICS_FONT_SP = 10..32
val FLOATING_LYRICS_CORNER_DP = 0..32
val FLOATING_LYRICS_PADDING_DP = 0..32
val FLOATING_LYRICS_LINES = 1..5
val FLOATING_LYRICS_OPACITY_PERCENT = 20..100
val FLOATING_LYRICS_EDGE_GAP_DP = 0..96
val FLOATING_LYRICS_WIDTH_PERCENT = 40..100
val FLOATING_LYRICS_OTHER_SIZE_PERCENT = 50..100
val FLOATING_LYRICS_OTHER_OPACITY_PERCENT = 20..100

@Serializable
enum class FloatingLyricsSide { LEFT, CENTER, RIGHT }

@Serializable
enum class FloatingLyricsTextAlign { AUTO, LEFT, CENTER, RIGHT }

@Serializable
enum class FloatingLyricsOtherLines { UPCOMING, AROUND }

@Serializable
enum class FloatingLyricsTranslation { OFF, BELOW, REPLACE }

@Serializable
enum class FloatingLyricAnimation {
    CAROUSEL,
    MORPH,
    APPEAR,
    BLOCKY,
    FADE,
    NONE,
}

package com.tanos.inami.feature.lyrics.overlay

import com.tanos.inami.model.FLOATING_LYRICS_MIDDLE
import com.tanos.inami.model.FloatingLyricsLayout
import com.tanos.inami.model.FloatingLyricsSide
import com.tanos.inami.model.FloatingLyricsTextAlign
import kotlin.math.abs
import kotlin.math.roundToInt

/** The edge a window hangs from. It grows away from that edge, so a longer line never pushes it off the screen. */
enum class VerticalDock { TOP, MIDDLE, BOTTOM }

internal val FloatingLyricsLayout.verticalDock: VerticalDock
    get() = when {
        verticalPermille < FLOATING_LYRICS_MIDDLE -> VerticalDock.TOP
        verticalPermille > FLOATING_LYRICS_MIDDLE -> VerticalDock.BOTTOM
        else -> VerticalDock.MIDDLE
    }

/** Distance from the docked edge, or 0 in the middle. */
internal fun FloatingLyricsLayout.verticalOffset(screenHeight: Int): Int = when (verticalDock) {
    VerticalDock.TOP -> (screenHeight * verticalPermille / 1000f).roundToInt()
    VerticalDock.BOTTOM -> (screenHeight * (1000 - verticalPermille) / 1000f).roundToInt()
    VerticalDock.MIDDLE -> 0
}

internal val FloatingLyricsSide.bias: Float
    get() = when (this) {
        FloatingLyricsSide.LEFT -> 0f
        FloatingLyricsSide.CENTER -> 0.5f
        FloatingLyricsSide.RIGHT -> 1f
    }

internal val VerticalDock.bias: Float
    get() = when (this) {
        VerticalDock.TOP -> 0f
        VerticalDock.MIDDLE -> 0.5f
        VerticalDock.BOTTOM -> 1f
    }

internal val FloatingLyricsLayout.textBias: Float
    get() = when (textAlign) {
        FloatingLyricsTextAlign.AUTO -> side.bias
        FloatingLyricsTextAlign.LEFT -> 0f
        FloatingLyricsTextAlign.CENTER -> 0.5f
        FloatingLyricsTextAlign.RIGHT -> 1f
    }

internal data class DropPoint(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val movedX: Int,
)

/**
 * Where a dropped window settles: the nearest side, and the middle of the screen when it lands close to it. A mostly
 * vertical drag keeps its side, because a wide window has so little room that a few pixels would change it.
 */
internal fun FloatingLyricsLayout.droppedAt(
    drop: DropPoint,
    screenWidth: Int,
    screenHeight: Int,
    edgeGap: Int,
    sideSlop: Int,
    middleSlop: Int,
): FloatingLyricsLayout {
    val nearest = if (abs(drop.movedX) < sideSlop) {
        side
    } else {
        FloatingLyricsSide.entries.minBy { abs(drop.left - restingLeft(it, drop.width, screenWidth, edgeGap)) }
    }
    val height = screenHeight.coerceAtLeast(1)
    val centre = drop.top + drop.height / 2
    val permille = when {
        abs(centre - height / 2) <= middleSlop -> FLOATING_LYRICS_MIDDLE
        centre < height / 2 -> (drop.top * 1000f / height).roundToInt().coerceIn(0, FLOATING_LYRICS_MIDDLE - 1)
        else -> (1000 - (height - drop.top - drop.height) * 1000f / height).roundToInt().coerceIn(FLOATING_LYRICS_MIDDLE + 1, 1000)
    }
    return copy(side = nearest, verticalPermille = permille)
}

private fun restingLeft(side: FloatingLyricsSide, width: Int, screenWidth: Int, edgeGap: Int): Int = when (side) {
    FloatingLyricsSide.LEFT -> edgeGap
    FloatingLyricsSide.CENTER -> (screenWidth - width) / 2
    FloatingLyricsSide.RIGHT -> screenWidth - width - edgeGap
}

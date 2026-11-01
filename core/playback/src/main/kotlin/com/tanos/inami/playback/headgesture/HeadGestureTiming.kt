package com.tanos.inami.playback.headgesture

import com.tanos.inami.model.HeadGestureSettings
import kotlin.math.roundToInt

/**
 * How long a gesture may take before it stops counting, for people who can't move their head quickly.
 * Five stops stretch the per-move limit (1 s at Quick, the measured default) and the gap allowed
 * between repeated moves (1.3 s) by the same factor. The quiet wait after the last move stays fixed,
 * so a slow setting never delays the action itself.
 */
object HeadGestureTiming {
    val SCALES: DoubleArray = doubleArrayOf(1.0, 1.5, 2.0, 2.5, 3.0)
    val POSITIONS: Int = SCALES.size

    fun position(moveTime: Float): Int = (moveTime.coerceIn(0f, 1f) * (POSITIONS - 1)).roundToInt()

    fun valueOf(position: Int): Float = position.coerceIn(0, POSITIONS - 1).toFloat() / (POSITIONS - 1)

    fun scale(moveTime: Float): Double = SCALES[position(moveTime)]

    fun maxMoveMs(moveTime: Float): Long = (DEFAULT_MAX_MOVE_MS * scale(moveTime)).toLong()

    fun pairGapMs(moveTime: Float): Long = (DEFAULT_PAIR_GAP_MS * scale(moveTime)).toLong()

    /** Detector settings for the user's snap check and move time. */
    fun params(settings: HeadGestureSettings): HeadGestureDetector.Params = HeadGestureDetector.Params(
        maxExcursionMs = maxMoveMs(settings.moveTime),
        pairGapMs = pairGapMs(settings.moveTime),
        snapSpeedDegrees = HeadGestureDetector.SNAP_SPEED_DEGREES.takeIf { settings.snapCheck },
    )

    const val DEFAULT_MAX_MOVE_MS: Long = 1_000
    const val DEFAULT_PAIR_GAP_MS: Long = 1_300
}

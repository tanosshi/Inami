package com.tanos.inami.playback.headgesture

import kotlin.math.roundToInt

/**
 * Turns the user's Feather ↔ Precise choice into the angle a move must pass to count: a share of the
 * gesture's recorded peak, clamped to 8–28°. Seven stops; 0.5 stays Balanced (0.575×), the value every
 * earlier build stored, and the stops below it reach down to small, deliberate head flicks.
 */
object HeadGestureSensitivity {
    const val DEFAULT: Float = 0.5f

    val MULTIPLIERS: DoubleArray = doubleArrayOf(0.22, 0.32, 0.45, 0.575, 0.62, 0.66, 0.70)
    val POSITIONS: Int = MULTIPLIERS.size

    const val MIN_TRIGGER_DEGREES: Double = 8.0
    const val MAX_TRIGGER_DEGREES: Double = 28.0

    /** Median peak of the reference recording, used until the user records their own gesture. */
    const val TYPICAL_PEAK_DEGREES: Double = 34.0

    fun position(sensitivity: Float): Int = (sensitivity.coerceIn(0f, 1f) * (POSITIONS - 1)).roundToInt()

    fun valueOf(position: Int): Float = position.coerceIn(0, POSITIONS - 1).toFloat() / (POSITIONS - 1)

    fun multiplier(sensitivity: Float): Double = MULTIPLIERS[position(sensitivity)]

    fun triggerDegrees(sensitivity: Float, peakDegrees: Double = TYPICAL_PEAK_DEGREES): Double =
        (multiplier(sensitivity) * peakDegrees).coerceIn(MIN_TRIGGER_DEGREES, MAX_TRIGGER_DEGREES)
}

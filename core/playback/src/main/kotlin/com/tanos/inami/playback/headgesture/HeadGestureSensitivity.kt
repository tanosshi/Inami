package com.tanos.inami.playback.headgesture

/**
 * Turns the user's Relaxed ↔ Precise choice into the angle a tilt or nod must pass to count:
 * a share of their recorded peak (0.45× relaxed … 0.70× precise), clamped to 15–28°.
 */
object HeadGestureSensitivity {
    const val DEFAULT: Float = 0.5f

    const val POSITIONS: Int = 5

    const val RELAXED_MULTIPLIER: Double = 0.45
    const val PRECISE_MULTIPLIER: Double = 0.70
    const val MIN_TRIGGER_DEGREES: Double = 15.0
    const val MAX_TRIGGER_DEGREES: Double = 28.0

    /** Median peak of the reference recording, used until the user records their own gesture. */
    const val TYPICAL_PEAK_DEGREES: Double = 34.0

    fun multiplier(sensitivity: Float): Double =
        RELAXED_MULTIPLIER + (PRECISE_MULTIPLIER - RELAXED_MULTIPLIER) * sensitivity.coerceIn(0f, 1f)

    fun triggerDegrees(sensitivity: Float, peakDegrees: Double = TYPICAL_PEAK_DEGREES): Double =
        (multiplier(sensitivity) * peakDegrees).coerceIn(MIN_TRIGGER_DEGREES, MAX_TRIGGER_DEGREES)
}

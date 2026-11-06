package com.tanos.inami.designsystem

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lift envelope for a sung word, 0 at rest and about 1 while held. The word springs up with a small overshoot when
 * its note starts, holds while it is sung, and is released on a second spring that dips a little below rest before
 * settling. Driven by elapsed time rather than the word's own progress, so short words don't jitter and a word still
 * settles while the next one rises.
 */
object LyricWordMotion {
    /** Shortest hold, so a very short word still rises far enough to read. */
    const val MIN_HOLD_MS = 120L

    /** How long a released word takes to come back to rest. */
    const val SETTLE_MS = 600L

    private const val RISE_DAMPING = 0.6f
    private const val RISE_FREQUENCY = 22f
    private const val SETTLE_DAMPING = 0.5f
    private const val SETTLE_FREQUENCY = 16f

    fun holdMs(durationMs: Long): Long = maxOf(durationMs, MIN_HOLD_MS)

    fun isSettling(elapsedMs: Long, durationMs: Long): Boolean = elapsedMs < holdMs(durationMs) + SETTLE_MS

    fun lift(elapsedMs: Long, durationMs: Long): Float {
        if (elapsedMs <= 0L) return 0f
        val hold = holdMs(durationMs)
        if (elapsedMs < hold) return 1f - spring(elapsedMs, RISE_DAMPING, RISE_FREQUENCY)
        val released = elapsedMs - hold
        if (released >= SETTLE_MS) return 0f
        return (1f - spring(hold, RISE_DAMPING, RISE_FREQUENCY)) * spring(released, SETTLE_DAMPING, SETTLE_FREQUENCY)
    }

    /** Underdamped spring released from rest at 1, so it leaves its start without a jolt. */
    private fun spring(elapsedMs: Long, damping: Float, frequency: Float): Float {
        val seconds = elapsedMs / 1000f
        val decay = damping * frequency
        val damped = frequency * sqrt(1f - damping * damping)
        return exp(-decay * seconds) * (cos(damped * seconds) + decay / damped * sin(damped * seconds))
    }
}

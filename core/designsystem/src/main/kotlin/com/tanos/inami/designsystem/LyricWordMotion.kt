package com.tanos.inami.designsystem

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Envelopes for the letters of a sung word, all pure functions of time since the letter's own moment. A seek or a
 * dropped frame therefore never leaves a letter in a wrong state.
 */
object LyricWordMotion {
    const val HOP_MS = 700L
    const val RELEASE_MS = 520L
    const val FADE_MS = 280L

    private const val HOP_PEAK_MS = 110f
    private const val MIN_HOLD_MS = 140L
    private const val RISE_DAMPING = 0.72f
    private const val RISE_FREQUENCY = 17f
    private const val RELEASE_FREQUENCY = 13f

    /** A flick upwards that peaks at 1 and lands without dipping below the line. */
    fun hop(elapsedMs: Long): Float {
        if (elapsedMs <= 0L || elapsedMs >= HOP_MS) return 0f
        val phase = elapsedMs / HOP_PEAK_MS
        return phase * exp(1f - phase)
    }

    /** Springs to about 1, stays there for [heldMs] and eases back without a bounce. */
    fun swell(elapsedMs: Long, heldMs: Long): Float {
        if (elapsedMs <= 0L) return 0f
        val hold = maxOf(heldMs, MIN_HOLD_MS)
        if (elapsedMs <= hold) return rise(elapsedMs)
        val released = elapsedMs - hold
        if (released >= RELEASE_MS) return 0f
        val phase = RELEASE_FREQUENCY * released / 1000f
        return rise(hold) * (1f + phase) * exp(-phase)
    }

    fun fade(elapsedMs: Long): Float {
        val phase = (elapsedMs.toFloat() / FADE_MS).coerceIn(0f, 1f)
        return phase * phase * (3f - 2f * phase)
    }

    private fun rise(elapsedMs: Long): Float {
        val seconds = elapsedMs / 1000f
        val decay = RISE_DAMPING * RISE_FREQUENCY
        val damped = RISE_FREQUENCY * sqrt(1f - RISE_DAMPING * RISE_DAMPING)
        return 1f - exp(-decay * seconds) * (cos(damped * seconds) + decay / damped * sin(damped * seconds))
    }
}

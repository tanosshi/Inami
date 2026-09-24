package com.tanos.inami.remote.session

import kotlin.math.pow
import kotlin.random.Random

/**
 * Exponential reconnect delay with a cap and symmetric jitter (FOCUS §67).
 *
 * Owned by the single reconnect loop of the session manager; not thread-safe. [attempt] counts the
 * delays handed out since the last [reset].
 */
class ReconnectBackoff(
    private val initialDelayMs: Long = DEFAULT_INITIAL_DELAY_MS,
    private val maxDelayMs: Long = DEFAULT_MAX_DELAY_MS,
    private val multiplier: Double = DEFAULT_MULTIPLIER,
    private val jitterRatio: Double = DEFAULT_JITTER_RATIO,
    private val random: Random = Random.Default,
) {
    init {
        require(initialDelayMs > 0) { "Initial delay must be positive" }
        require(maxDelayMs >= initialDelayMs) { "Maximum delay must not be below the initial delay" }
        require(multiplier >= 1.0) { "Multiplier must be at least 1" }
        require(jitterRatio >= 0.0 && jitterRatio < 1.0) { "Jitter ratio must be in [0, 1)" }
    }

    var attempt: Int = 0
        private set

    /** Base delay for the next attempt before jitter, already capped. */
    fun peekBaseDelayMs(): Long = baseDelayMs(attempt)

    fun nextDelayMs(): Long {
        val base = baseDelayMs(attempt)
        if (attempt < Int.MAX_VALUE) attempt++
        if (jitterRatio == 0.0) return base
        val factor = 1.0 - jitterRatio + 2.0 * jitterRatio * random.nextDouble()
        return (base * factor).toLong().coerceIn(1L, maxDelayMs)
    }

    fun reset() {
        attempt = 0
    }

    private fun baseDelayMs(forAttempt: Int): Long {
        val raw = initialDelayMs * multiplier.pow(forAttempt)
        return if (raw.isNaN() || raw >= maxDelayMs) maxDelayMs else raw.toLong()
    }

    companion object {
        const val DEFAULT_INITIAL_DELAY_MS = 1_000L
        const val DEFAULT_MAX_DELAY_MS = 30_000L
        const val DEFAULT_MULTIPLIER = 2.0
        const val DEFAULT_JITTER_RATIO = 0.2
    }
}

package com.tanos.inami.data.internal

import com.tanos.inami.model.BoredSignal
import com.tanos.inami.model.EnergyScore
import com.tanos.inami.model.GenrePlayCount
import java.time.LocalDate


internal object BoredDetector {
    const val MIN_SKIPS = 3
    const val SKIP_WINDOW_MS = 60_000L

    fun evaluate(skipsInWindow: Int, spanMs: Long, rage: Boolean): BoredSignal =
        when {
            rage -> BoredSignal.CONSECUTIVE_SKIPS
            skipsInWindow >= MIN_SKIPS && spanMs <= SKIP_WINDOW_MS -> BoredSignal.CONSECUTIVE_SKIPS
            else -> BoredSignal.NONE
        }
}

/**
 * What the listener's own play history says about their energy right now: which genres they play and how intense
 * those genres are. Smart Shuffle uses it to tune the queue to the library instead of to one seed track.
 */
internal object DailyScoreCalculator {
    private val ENERGY_WEIGHTS = mapOf(
        "metal" to 95, "punk" to 92, "rock" to 80, "electronic" to 85, "dance" to 88,
        "hip hop" to 78, "rap" to 78, "pop" to 65, "indie" to 55, "jazz" to 45,
        "classical" to 25, "ambient" to 15, "acoustic" to 35, "folk" to 40, "r&b" to 60,
    )

    fun calculate(
        histogram: List<GenrePlayCount>,
        skipRate: Float,
        localDate: String = LocalDate.now().toString(),
    ): EnergyScore {
        if (histogram.isEmpty()) {
            return EnergyScore(localDate = localDate, energy = 0, mainstream = 0, topGenres = emptyList())
        }
        val totalPlays = histogram.sumOf { it.playCount }.coerceAtLeast(1)
        val weightedEnergy = histogram.sumOf { bucket ->
            val w = ENERGY_WEIGHTS[bucket.genre.lowercase()] ?: 50
            w.toLong() * bucket.playCount
        }.toDouble() / totalPlays
        val energy = (weightedEnergy * (1.0 - skipRate.coerceIn(0f, 1f) * 0.4)).toInt().coerceIn(0, 100)

        val sorted = histogram.sortedByDescending { it.playCount }
        val topShare = sorted.take(3).sumOf { it.playCount }.toDouble() / totalPlays
        val mainstream = (topShare * 100).toInt().coerceIn(0, 100)

        return EnergyScore(
            localDate = localDate,
            energy = energy,
            mainstream = mainstream,
            topGenres = sorted.take(5).map { it.genre },
        )
    }
}

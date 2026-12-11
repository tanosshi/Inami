package com.tanos.inami.data.analysis

import com.tanos.inami.database.SongSignalRow

/**
 * How energetic each song sounds, 0 to 100, measured against the rest of the same library: impact, loudness, density
 * and tempo are each ranked among the library's songs, so a quiet acoustic library still spreads from calm to lively
 * instead of every song reading as calm against some absolute scale.
 */
class SoundEnergyScale(rows: List<SongSignalRow>) {
    private val impacts = rows.mapNotNull { it.impact }.toDoubleArray().apply { sort() }
    private val loudness = rows.mapNotNull { it.loudness?.takeIf { value -> value > SILENT_DBFS } }.toDoubleArray().apply { sort() }
    private val densities = rows.mapNotNull { it.density }.toDoubleArray().apply { sort() }
    private val tempos = rows.filter { it.hasSteadyTempo() }.map { it.bpm }.toDoubleArray().apply { sort() }

    val songCount: Int = impacts.size

    private val composites = rows.mapNotNull(::composite).toDoubleArray().apply { sort() }

    fun energy(row: SongSignalRow): Double? = composite(row)?.let { 100.0 * rank(composites, it) }

    private fun composite(row: SongSignalRow): Double? {
        val impact = row.impact ?: return null
        var weighted = IMPACT_WEIGHT * rank(impacts, impact)
        var weights = IMPACT_WEIGHT
        row.loudness?.takeIf { it > SILENT_DBFS }?.let {
            weighted += LOUDNESS_WEIGHT * rank(loudness, it)
            weights += LOUDNESS_WEIGHT
        }
        row.density?.let {
            weighted += DENSITY_WEIGHT * rank(densities, it)
            weights += DENSITY_WEIGHT
        }
        if (row.hasSteadyTempo()) {
            weighted += TEMPO_WEIGHT * rank(tempos, row.bpm)
            weights += TEMPO_WEIGHT
        }
        return weighted / weights
    }

    private fun rank(sorted: DoubleArray, value: Double): Double {
        if (sorted.isEmpty()) return 0.5
        val below = lowerBound(sorted, value)
        val upTo = upperBound(sorted, value)
        return ((below + upTo) / 2.0 / sorted.size).coerceIn(0.0, 1.0)
    }

    private fun lowerBound(sorted: DoubleArray, value: Double): Int {
        var low = 0
        var high = sorted.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (sorted[middle] < value) low = middle + 1 else high = middle
        }
        return low
    }

    private fun upperBound(sorted: DoubleArray, value: Double): Int {
        var low = 0
        var high = sorted.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (sorted[middle] <= value) low = middle + 1 else high = middle
        }
        return low
    }

    private fun SongSignalRow.hasSteadyTempo(): Boolean = bpm > 0.0 && confidence >= STEADY_TEMPO_CONFIDENCE

    private companion object {
        const val IMPACT_WEIGHT = 0.35
        const val LOUDNESS_WEIGHT = 0.25
        const val DENSITY_WEIGHT = 0.2
        const val TEMPO_WEIGHT = 0.2
        const val STEADY_TEMPO_CONFIDENCE = 0.2
        const val SILENT_DBFS = -59.0
    }
}

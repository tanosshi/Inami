package com.tanos.inami.data

import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

interface ListeningHabitsRepository {
    fun observeChanges(): Flow<Long>

    suspend fun collectionScores(moment: ListeningMoment, skipAware: Boolean): HabitCollectionScores

    suspend fun songAffinity(songIds: Collection<Long>, moment: ListeningMoment, skipAware: Boolean): Map<Long, Double>

    suspend fun skipStats(songIds: Collection<Long>): Map<Long, SongSkipStats>

    suspend fun refreshLastFmLinks(force: Boolean = false)
}

data class ListeningMoment(val epochSec: Long, val utcOffsetSec: Int) {
    companion object {
        const val GRANULARITY_SEC = 15L * 60L

        fun now(zone: ZoneId = ZoneId.systemDefault(), nowMs: Long = System.currentTimeMillis()): ListeningMoment {
            val epochSec = nowMs / 1_000L
            val rounded = epochSec - Math.floorMod(epochSec, GRANULARITY_SEC)
            return ListeningMoment(rounded, zone.rules.getOffset(Instant.ofEpochSecond(rounded)).totalSeconds)
        }
    }
}

data class HabitCollectionScores(
    val albums: Map<Long, Double> = emptyMap(),
    val artists: Map<Long, Double> = emptyMap(),
    val playlists: Map<Long, Double> = emptyMap(),
)

data class SongSkipStats(val plays: Int, val earlySkips: Int) {
    val skipRate: Double get() = if (plays + earlySkips == 0) 0.0 else earlySkips.toDouble() / (plays + earlySkips)
}

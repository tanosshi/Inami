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

    fun observeReadiness(): Flow<HabitDataReadiness>
}

enum class LastFmHabitSource {
    NOT_CONNECTED,
    TRACKING_OFF,
    HABITS_HIDDEN,
    HISTORY_MISSING,
    HISTORY_DOWNLOADING,
    NO_MATCHES,
    READY,
}

data class HabitDataReadiness(
    val localPlays: Int,
    val lastFmLinkedSongs: Int,
    val lastFm: LastFmHabitSource,
) {
    val isEnough: Boolean get() = localPlays >= MIN_LOCAL_PLAYS || lastFmLinkedSongs >= MIN_LINKED_SONGS

    companion object {
        const val MIN_LOCAL_PLAYS = 50
        const val MIN_LINKED_SONGS = 25
    }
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

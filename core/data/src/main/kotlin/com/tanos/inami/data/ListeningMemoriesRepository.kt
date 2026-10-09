package com.tanos.inami.data

import com.tanos.inami.model.LastFmSurface
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

/**
 * Looking back at this device's listening history, blended with the downloaded Last.fm history when the user
 * allows it: what was played on this date in earlier years, and favourites that have gone quiet.
 */
interface ListeningMemoriesRepository {
    /** Emits whenever a play is recorded. */
    fun observeHistoryChanges(): Flow<Long>

    /** Songs the user asked Rediscover not to suggest again. The first emission is the stored set. */
    fun observeHiddenRediscoveries(): Flow<Set<Long>>

    suspend fun onThisDay(date: LocalDate, zone: ZoneId): OnThisDayMemories

    /**
     * Favourites that have gone quiet, best first. [lastFmSurface] is the Last.fm setting that must allow the
     * downloaded history to take part.
     */
    suspend fun rediscoveries(
        nowEpochSec: Long,
        lastFmSurface: LastFmSurface = LastFmSurface.MEMORIES,
        limit: Int = DEFAULT_REDISCOVERY_COUNT,
    ): List<RediscoveryPick>

    suspend fun hideRediscovery(songId: Long)

    suspend fun unhideRediscovery(songId: Long)
}

const val DEFAULT_REDISCOVERY_COUNT = 40

/** [widened] when the exact date had too little, so the days either side were included. */
data class OnThisDayMemories(
    val date: LocalDate,
    val widened: Boolean,
    val local: List<OnThisDayLocalPlay>,
    val lastFm: List<OnThisDayScrobble>,
) {
    val isEmpty: Boolean get() = local.isEmpty() && lastFm.isEmpty()
}

data class OnThisDayLocalPlay(val songId: Long, val year: Int, val plays: Int)

data class OnThisDayScrobble(val title: String, val artist: String, val year: Int, val plays: Int)

data class RediscoveryPick(
    val songId: Long,
    val plays: Long,
    val lastPlayedEpochSec: Long,
    val score: Double,
    val fromLastFm: Boolean,
)

package com.tanos.inami.data

import com.tanos.inami.model.LastFmSurface
import com.tanos.inami.model.onlineSongId
import com.tanos.inami.model.onlineTrackKey
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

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

    /** Which of [tracks] (songs not in the library) can be streamed, each with its link and cover. */
    suspend fun streamable(tracks: List<HistoryTrack>): List<HistoryTrack> = emptyList()

    /**
     * Favourites that have gone quiet and fit what the user plays lately, best first. [lastFmSurface] is the Last.fm setting that must allow the
     * downloaded history to take part.
     */
    suspend fun rediscoveries(
        nowEpochSec: Long,
        lastFmSurface: LastFmSurface = LastFmSurface.MEMORIES,
        limit: Int = DEFAULT_REDISCOVERY_COUNT,
    ): List<RediscoveryPick>

    /**
     * The Home row. It is drawn once per day and kept for the rest of the session; [reshuffle] draws a new one.
     * Songs shown in recent rows step aside so the row keeps changing.
     */
    suspend fun rediscoverSelection(
        nowEpochSec: Long,
        reshuffle: Boolean,
        limit: Int = HOME_REDISCOVERY_COUNT,
    ): RediscoverSelection

    /**
     * Goes up whenever forgotten favourites are drawn again, by Rediscover on Home or the Forgotten favourites
     * playlist, so the other one follows.
     */
    val rediscoverGeneration: StateFlow<Long>

    /** Draws forgotten favourites again everywhere they show; returns the new [rediscoverGeneration]. */
    suspend fun reshuffleRediscoveries(): Long

    /** Which of [songIds] were played, even partly, since [sinceEpochSec]. */
    suspend fun playedSince(songIds: List<Long>, sinceEpochSec: Long): Set<Long>

    suspend fun hideRediscovery(songId: Long)

    suspend fun unhideRediscovery(songId: Long)
}

const val DEFAULT_REDISCOVERY_COUNT = 40
const val HOME_REDISCOVERY_COUNT = 12

data class RediscoverSelection(val picks: List<RediscoveryPick>, val pickedAtEpochSec: Long)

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

/**
 * A pick that is no longer (or never was) in the library: [songId] is then [HistoryTrack.songId], a negative id that
 * never matches a library row, and [track] says what to stream.
 */
data class RediscoveryPick(
    val songId: Long,
    val plays: Long,
    val lastPlayedEpochSec: Long,
    val score: Double,
    val fromLastFm: Boolean,
    val track: HistoryTrack? = null,
)

/** A song from the listening history without a library row: scrobbled, streamed, or removed from the library. */
data class HistoryTrack(
    val title: String,
    val artist: String,
    val durationMs: Long = 0L,
    val sourceUrl: String? = null,
    val artworkUrl: String? = null,
) {
    val key: String get() = onlineTrackKey(title, artist)
    val songId: Long get() = onlineSongId(key)
}

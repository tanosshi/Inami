package com.tanos.inami.data

import com.tanos.inami.model.ArtistPlayCount
import com.tanos.inami.model.GenrePlayCount
import com.tanos.inami.model.HistorySongPlayCount
import com.tanos.inami.model.PlayEvent
import com.tanos.inami.model.RecentPlay
import com.tanos.inami.model.SongPlayCount
import kotlinx.coroutines.flow.Flow

interface PlayStatsRepository {
    suspend fun record(event: PlayEvent)

    fun observeTopSongs(limit: Int = 50): Flow<List<SongPlayCount>>

    fun observePlayedSongIds(): Flow<List<Long>>

    fun observeRecentPlays(
        startSec: Long?,
        endSec: Long?,
        limit: Int = 1_000,
    ): Flow<List<RecentPlay>>

    fun observeTopSongsInRange(
        startSec: Long?,
        endSec: Long?,
        limit: Int = 50,
    ): Flow<List<HistorySongPlayCount>>

    fun observeTopArtists(limit: Int = 50): Flow<List<ArtistPlayCount>>

    fun observeTotalListeningMs(): Flow<Long>

    fun observeTotalPlayCount(): Flow<Long>

    fun observePlayedArtistCount(): Flow<Int>

    fun observeGenreHistogram(): Flow<List<GenrePlayCount>>

    fun observeTopArtistsSince(sinceSec: Long, limit: Int = 50): Flow<List<ArtistPlayCount>> = observeTopArtists(limit)

    fun observeGenreHistogramSince(sinceSec: Long): Flow<List<GenrePlayCount>> = observeGenreHistogram()

    suspend fun playCount(songId: Long): Int
}

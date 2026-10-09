package com.tanos.inami.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Home's statistics from this device's own play history, in the shape every backend shares, so a screen that
 * reads [HomeStatsRepository] shows the right library's statistics after a switch (D12).
 */
class PlayStatsHomeStats(
    playStats: PlayStatsRepository,
    scope: CoroutineScope,
    limit: Int = DEFAULT_LIMIT,
) : HomeStatsRepository {
    override val state: StateFlow<HomeStats> = combine(
        playStats.observeTopSongs(limit),
        playStats.observeTopArtists(limit),
        playStats.observeGenreHistogram(),
        playStats.observeRecentPlays(startSec = null, endSec = null, limit = RECENT_PLAY_LIMIT),
    ) { songs, artists, genres, recent ->
        HomeStats(
            recentSongIds = recent.map { it.songId }.distinct(),
            topSongIds = songs.map { it.songId },
            artistPlayCounts = artists.associate { it.artistId to it.playCount },
            genrePlayCounts = genres.associate { it.genre to it.playCount },
        )
    }.stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), HomeStats())

    override fun close() = Unit

    private companion object {
        const val DEFAULT_LIMIT = 50
        const val RECENT_PLAY_LIMIT = 120
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

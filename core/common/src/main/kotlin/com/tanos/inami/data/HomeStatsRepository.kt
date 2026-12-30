package com.tanos.inami.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class HomeStats(
    val recentSongIds: List<Long> = emptyList(),
    val topSongIds: List<Long> = emptyList(),
    val artistPlayCounts: Map<Long, Int> = emptyMap(),
    val genrePlayCounts: Map<String, Int> = emptyMap(),
    /** Plays of [topSongIds]; empty when the backend only knows their order. */
    val songPlayCounts: Map<Long, Int> = emptyMap(),
)

interface HomeStatsRepository : AutoCloseable {
    val state: StateFlow<HomeStats>

    /**
     * Top songs, artists and genres from plays since [sinceSec] (all time when null). Backends that cannot
     * narrow the window return their all-time [state].
     */
    fun rangedStats(sinceSec: Long?): Flow<HomeStats> = state
}

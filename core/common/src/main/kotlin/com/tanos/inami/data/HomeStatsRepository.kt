package com.tanos.inami.data

import kotlinx.coroutines.flow.StateFlow

data class HomeStats(
    val recentSongIds: List<Long> = emptyList(),
    val topSongIds: List<Long> = emptyList(),
    val artistPlayCounts: Map<Long, Int> = emptyMap(),
    val genrePlayCounts: Map<String, Int> = emptyMap(),
)

interface HomeStatsRepository : AutoCloseable {
    val state: StateFlow<HomeStats>
}

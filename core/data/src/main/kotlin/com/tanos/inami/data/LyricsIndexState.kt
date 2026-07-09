package com.tanos.inami.data

sealed class IndexState {
    data object Idle : IndexState()

    data class Indexing(
        val currentSong: String,
        val progress: Float,
        val indexedCount: Int,
        val totalCount: Int,
        val estimatedTimeRemainingMs: Long,
    ) : IndexState()

    data class Paused(
        val progress: Float,
        val indexedCount: Int,
        val totalCount: Int,
    ) : IndexState()

    data class Completed(val indexedCount: Int, val durationMs: Long) : IndexState()

    data class Error(val error: String) : IndexState()
}

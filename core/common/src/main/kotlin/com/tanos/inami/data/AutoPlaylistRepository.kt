package com.tanos.inami.data

import com.tanos.inami.model.AutoPlaylistKind
import kotlinx.coroutines.flow.Flow

interface AutoPlaylistRepository {
    fun observeStatus(): Flow<Map<AutoPlaylistKind, AutoPlaylistStatus>>

    suspend fun setEnabled(kind: AutoPlaylistKind, enabled: Boolean)

    suspend fun kindFor(playlistId: Long): AutoPlaylistKind?

    /**
     * [redraw] is for a refresh the user asked for: Forgotten favourites is drawn anew (Rediscover on Home follows)
     * and scrobbles made since the last catch-up count too.
     */
    suspend fun refresh(kinds: Set<AutoPlaylistKind>? = null, redraw: Boolean = false)

    fun refreshInBackground(kinds: Set<AutoPlaylistKind>? = null, redraw: Boolean = true)

    suspend fun syncSchedule()

    /** Switches every kind on once, the first time a finished Last.fm import brings enough history to fill them. */
    suspend fun enableAfterLastFmImport(username: String) = Unit
}

data class AutoPlaylistStatus(
    val playlistId: Long? = null,
    val songCount: Int = 0,
    val updatedAtMs: Long? = null,
    val refreshing: Boolean = false,
    val failure: String? = null,
    /** All-time plays per entry for On repeat, keyed by [playCountKey]; the larger of local plays and scrobbles. */
    val playCounts: Map<String, Int> = emptyMap(),
    /** What the last run found and dropped, so settings can explain a short or empty list. */
    val report: AutoPlaylistReport = AutoPlaylistReport(),
) {
    companion object {
        fun playCountKey(songId: Long): String = "local:$songId"

        fun onlinePlayCountKey(sourceId: String): String = "online:$sourceId"
    }
}

/**
 * One run's counts: how many songs qualified, and how many a filter removed before writing.
 * [counted] separates a status that never ran from a run that found nothing.
 */
data class AutoPlaylistReport(
    val found: Int = 0,
    val skipped: Int = 0,
    val excluded: Int = 0,
    val counted: Boolean = false,
    /** Songs would have qualified with scrobbles, but no Last.fm account is linked. */
    val lastFmMissing: Boolean = false,
)

package com.tanos.inami.data

import com.tanos.inami.model.AutoPlaylistKind
import kotlinx.coroutines.flow.Flow

interface AutoPlaylistRepository {
    fun observeStatus(): Flow<Map<AutoPlaylistKind, AutoPlaylistStatus>>

    suspend fun setEnabled(kind: AutoPlaylistKind, enabled: Boolean)

    suspend fun kindFor(playlistId: Long): AutoPlaylistKind?

    suspend fun refresh(kinds: Set<AutoPlaylistKind>? = null, redraw: Boolean = false)

    fun refreshInBackground(kinds: Set<AutoPlaylistKind>? = null, redraw: Boolean = true)

    suspend fun syncSchedule()

    suspend fun enableAfterLastFmImport(username: String) = Unit
}

data class AutoPlaylistStatus(
    val playlistId: Long? = null,
    val songCount: Int = 0,
    val updatedAtMs: Long? = null,
    val refreshing: Boolean = false,
    val failure: String? = null,
    val playCounts: Map<String, Int> = emptyMap(),
    val report: AutoPlaylistReport = AutoPlaylistReport(),
) {
    companion object {
        fun playCountKey(songId: Long): String = "local:$songId"

        fun onlinePlayCountKey(sourceId: String): String = "online:$sourceId"
    }
}

/**
 * One run's counts: how many songs qualified, and how many a filter removed before writing.
 * [usable] is what was left for the playlist, also when that was too few to make one.
 * [counted] separates a status that never ran from a run that found nothing.
 */
data class AutoPlaylistReport(
    val found: Int = 0,
    val skipped: Int = 0,
    val excluded: Int = 0,
    val usable: Int = 0,
    val counted: Boolean = false,
    val lastFmMissing: Boolean = false,
)

interface SoundPlaylistRepository {
    fun observePlaylists(): Flow<SoundPlaylistsStatus>

    suspend fun setEnabled(enabled: Boolean)

    suspend fun setLimit(limit: Int)

    fun refreshInBackground()
}

data class SoundPlaylistsStatus(
    val playlists: List<SoundPlaylistSummary> = emptyList(),
    val refreshing: Boolean = false,
    val analysedSongs: Int = 0,
)

data class SoundPlaylistSummary(val playlistId: Long, val name: String, val songCount: Int)

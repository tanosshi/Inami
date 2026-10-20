package com.tanos.inami.data

import com.tanos.inami.model.AutoPlaylistKind
import kotlinx.coroutines.flow.Flow

interface AutoPlaylistRepository {
    fun observeStatus(): Flow<Map<AutoPlaylistKind, AutoPlaylistStatus>>

    suspend fun setEnabled(kind: AutoPlaylistKind, enabled: Boolean)

    suspend fun kindFor(playlistId: Long): AutoPlaylistKind?

    suspend fun refresh(kinds: Set<AutoPlaylistKind>? = null)

    fun refreshInBackground(kinds: Set<AutoPlaylistKind>? = null)

    suspend fun syncSchedule()
}

data class AutoPlaylistStatus(
    val playlistId: Long? = null,
    val songCount: Int = 0,
    val updatedAtMs: Long? = null,
    val refreshing: Boolean = false,
    val failure: String? = null,
)

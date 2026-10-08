package com.tanos.inami.data

import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.StateFlow

interface MissingSongRecovery {
    val states: StateFlow<Map<Long, MissingSongRecoveryState>>

    fun recover(song: Song)

    fun addAsOnlineEntry(playlistId: Long, song: Song)

    fun dismiss(songId: Long)
}

sealed interface MissingSongRecoveryState {
    data object Searching : MissingSongRecoveryState

    data class Downloading(val progress: Float?) : MissingSongRecoveryState

    data object Adding : MissingSongRecoveryState

    data class Failed(val reason: String) : MissingSongRecoveryState
}

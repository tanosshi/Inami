package com.tanos.inami.feature.library.playlist

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Tells open YouTube Music playlist screens that another screen changed a playlist remotely, so they
 * refetch it instead of showing their cached track list.
 */
@Singleton
class PlaylistEditSignals @Inject constructor() {
    private val _onlineChanged = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val onlineChanged: SharedFlow<String> = _onlineChanged.asSharedFlow()

    fun onlinePlaylistChanged(remotePlaylistId: String) {
        _onlineChanged.tryEmit(remotePlaylistId)
    }
}

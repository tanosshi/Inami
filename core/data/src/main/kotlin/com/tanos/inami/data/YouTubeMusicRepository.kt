package com.tanos.inami.data

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.YouTubeMusicLibrary
import kotlinx.coroutines.flow.StateFlow

interface YouTubeMusicRepository {
    val connection: StateFlow<YouTubeMusicConnection>

    suspend fun connect(cookieText: String): Result<YouTubeMusicLibrary>
    suspend fun refreshLibrary(): Result<YouTubeMusicLibrary>
    suspend fun playlistTracks(playlistId: String): Result<List<RemoteTrack>>
    suspend fun diagnosticReport(): String
    suspend fun disconnect()
}

sealed interface YouTubeMusicConnection {
    data object Disconnected : YouTubeMusicConnection
    data object Loading : YouTubeMusicConnection
    data class Connected(val library: YouTubeMusicLibrary) : YouTubeMusicConnection
    data class Error(val message: String) : YouTubeMusicConnection
}

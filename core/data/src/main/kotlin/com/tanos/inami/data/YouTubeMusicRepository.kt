package com.tanos.inami.data

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.RecommendationFailure
import com.tanos.inami.model.RecommendationProviderResult
import com.tanos.inami.model.YouTubeMusicLibrary
import com.tanos.inami.model.YouTubeMusicPlaylist
import kotlinx.coroutines.flow.StateFlow

interface YouTubeMusicRepository {
    val connection: StateFlow<YouTubeMusicConnection>

    suspend fun connect(cookieText: String): Result<YouTubeMusicLibrary>
    suspend fun refreshLibrary(): Result<YouTubeMusicLibrary>
    suspend fun playlistTracks(playlistId: String, preferCache: Boolean = true): Result<List<RemoteTrack>>
    suspend fun playlistMetadata(playlistId: String): Result<YouTubeMusicPlaylist>
    suspend fun warmPlaylistTracksCache()

    /** Tracks how long the streaming engine has been off; purges cached playlists after 12h. */
    suspend fun onStreamingEngineState(enabled: Boolean)
    suspend fun searchTrack(query: String): Result<RemoteTrack?>
    suspend fun startRadio(seedVideoId: String, limit: Int = 25): RecommendationProviderResult =
        RecommendationProviderResult.Failure(RecommendationFailure.UNAVAILABLE)
    suspend fun continueRadio(
        continuation: String,
        mode: com.tanos.inami.model.YouTubeRecommendationMode,
        limit: Int = 25,
    ): RecommendationProviderResult =
        RecommendationProviderResult.Failure(RecommendationFailure.UNAVAILABLE)
    suspend fun searchPlaylists(query: String, limit: Int = 8): Result<List<YouTubeMusicPlaylist>> =
        Result.success(emptyList())
    suspend fun addToPlaylist(remotePlaylistId: String, videoIds: List<String>): Result<Map<String, String>>
    suspend fun removeFromPlaylist(remotePlaylistId: String, setVideoIdByVideoId: Map<String, String>): Result<Int>
    suspend fun deletePlaylist(remotePlaylistId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Deleting YouTube Music playlists is unavailable."))
    suspend fun diagnosticReport(): String
    suspend fun exportSession(): String? = null
    suspend fun disconnect()
}

sealed interface YouTubeMusicConnection {
    data object Disconnected : YouTubeMusicConnection
    data object Loading : YouTubeMusicConnection
    data class Connected(
        val library: YouTubeMusicLibrary,
        val isRefreshing: Boolean = false,
        val refreshError: String? = null,
        val lastSuccessfulUpdateMillis: Long = 0L,
    ) : YouTubeMusicConnection
    data class Error(val message: String) : YouTubeMusicConnection
}

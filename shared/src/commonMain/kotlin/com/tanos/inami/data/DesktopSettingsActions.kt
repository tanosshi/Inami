package com.tanos.inami.data

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.model.RemoteTrack
import kotlinx.coroutines.flow.StateFlow

data class DesktopActionState(
    val title: String = "",
    val message: String = "",
    val details: List<String> = emptyList(),
    val running: Boolean = false,
    val error: Boolean = false,
    val canClear: Boolean = false,
    val canExport: Boolean = false,
    val primaryActionLabel: String? = null,
)

sealed interface CrossSyncActionState {
    data object Idle : CrossSyncActionState
    data class Running(val completed: Int, val total: Int, val current: String) : CrossSyncActionState
    data class Complete(val report: CrossSyncReport) : CrossSyncActionState
    data class Error(val message: String) : CrossSyncActionState
}

interface DesktopSettingsActions : AutoCloseable {
    val actionState: StateFlow<DesktopActionState?>
    val youtubeMusicConnection: StateFlow<YouTubeMusicConnection>
    val profile: StateFlow<ProfileUiState>
    val crossSyncState: StateFlow<CrossSyncActionState>
    val playlists: StateFlow<List<Playlist>>
    val crossSyncLinks: StateFlow<List<CrossSyncPlaylistLink>>

    fun log(message: String)

    suspend fun pickDownloadFolder(): Result<String>
    suspend fun getYouTubeMusicPlaylistTracks(playlistId: String): Result<List<RemoteTrack>>
    fun browserYouTubeMusicLogin()
    fun importYouTubeMusicCookies()
    fun refreshYouTubeMusic()
    fun disconnectYouTubeMusic()
    fun startYouTubeMusicDownloads(settings: AppSettings)
    fun syncNow(settings: AppSettings)
    fun cancelCrossSync()
    fun linkPlaylists(localPlaylistId: Long, remotePlaylistId: String, primary: CrossSyncPrimary, missingTrackPolicy: CrossSyncMissingTrackPolicy)
    fun unlinkPlaylist(localPlaylistId: Long)
    fun connectLastFm()
    fun refreshLastFm()
    fun disconnectLastFm()
    fun exportBackup(settings: AppSettings)
    fun importBackup()
    fun showDownloads()
    fun showLogs()
    fun showDebug()
    fun showTelemetry()
    fun showBpmAnalysis()
    fun showRecommendationAnalysis()
    fun showTrueSongs(settings: AppSettings)
    fun runPrimaryAction()
    fun clearCurrentData()
    fun exportCurrentData()
    fun dismissAction()
}

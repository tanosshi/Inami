package com.tanos.inami.feature.library.playlist

import com.tanos.inami.data.PendingCrossSyncState
import com.tanos.inami.data.PendingPlaylistTrack
import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.CrossSyncPrimary
import com.tanos.inami.data.CrossSyncReport
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.CrossSyncMethod
import com.tanos.inami.model.CrossSyncStrategy
import com.tanos.inami.model.Playlist
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlaylistCrossSyncViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val crossSyncRepository: CrossSyncRepository,
    private val youtubeMusicRepository: YouTubeMusicRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    private val playlistId = MutableStateFlow<Long?>(null)
    private val runState = MutableStateFlow<PlaylistCrossSyncRunState>(PlaylistCrossSyncRunState.Idle)
    private val primaryUpdating = MutableStateFlow(false)

    val uiState = playlistId
        .flatMapLatest { id -> id?.let(::observeState) ?: flowOf(PlaylistCrossSyncUiState()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PlaylistCrossSyncUiState(),
        )

    fun load(playlistId: Long) {
        if (this.playlistId.value == playlistId) return
        runState.value = PlaylistCrossSyncRunState.Idle
        this.playlistId.value = playlistId
    }

    fun setPrimary(primary: CrossSyncPrimary) {
        val state = uiState.value
        val link = state.link ?: return
        if (link.primary == primary || state.primaryUpdating) return
        viewModelScope.launch {
            primaryUpdating.value = true
            runCatching { playlistRepository.updateCrossSyncPrimary(link.localPlaylistId, primary) }
                .onFailure { error ->
                    runState.value = PlaylistCrossSyncRunState.Error(
                        error.userMessage ?: "Could not update the sync direction.",
                    )
                }
            primaryUpdating.value = false
        }
    }

    fun syncNow() = sync(CrossSyncStrategy.MAIN_SOURCE)

    fun syncBasedOnDateModified() = sync(CrossSyncStrategy.ADDED_DATE)

    private fun sync(strategy: CrossSyncStrategy) {
        val state = uiState.value
        val id = state.playlistId ?: return
        if (state.link == null || state.runState is PlaylistCrossSyncRunState.Running) return
        viewModelScope.launch {
            runState.value = PlaylistCrossSyncRunState.Running(strategy)
            val method = settingsRepository.observeSettings().first().crossSyncMethod
            crossSyncRepository.syncYouTubeMusicPlaylist(id, strategy, method)
                .onSuccess { report ->
                    runState.value = PlaylistCrossSyncRunState.Complete(strategy, report)
                }
                .onFailure { error ->
                    runState.value = PlaylistCrossSyncRunState.Error(
                        error.userMessage ?: "Cross-sync failed.",
                    )
                }
        }
    }

    private fun observeState(id: Long): Flow<PlaylistCrossSyncUiState> {
        val base = combine(
            playlistRepository.observePlaylist(id),
            playlistRepository.observeCrossSyncLinks(),
            youtubeMusicRepository.connection,
            settingsRepository.observeSettings(),
        ) { playlist, links, connection, settings ->
            val link = links.firstOrNull { it.localPlaylistId == id && !it.autoLinked }
            PlaylistCrossSyncBaseState(
                playlistId = id,
                playlist = playlist,
                link = link,
                remotePlaylistName = remotePlaylistName(link, connection),
                connected = connection is YouTubeMusicConnection.Connected,
                animationSpeed = settings.animationSpeed,
                method = settings.crossSyncMethod,
            )
        }
        val failedDownloads = playlistRepository.observePendingCrossSyncDownloads(id)
            .map { pending -> pending.filter { it.state != PendingCrossSyncState.ACTIVE } }
            .distinctUntilChanged()
        return combine(base, runState, primaryUpdating, failedDownloads) { current, run, updating, failed ->
            PlaylistCrossSyncUiState(
                playlistId = current.playlistId,
                playlistName = current.playlist?.name ?: "Local playlist",
                remotePlaylistName = current.remotePlaylistName,
                link = current.link,
                connected = current.connected,
                animationSpeed = current.animationSpeed,
                method = current.method,
                runState = run,
                primaryUpdating = updating,
                failedDownloads = failed,
            )
        }
    }
}

private data class PlaylistCrossSyncBaseState(
    val playlistId: Long,
    val playlist: Playlist?,
    val link: CrossSyncPlaylistLink?,
    val remotePlaylistName: String,
    val connected: Boolean,
    val animationSpeed: AnimationSpeed,
    val method: CrossSyncMethod,
)

internal fun remotePlaylistName(
    link: CrossSyncPlaylistLink?,
    connection: YouTubeMusicConnection,
): String {
    val remoteId = link?.remotePlaylistId ?: return "YouTube Music playlist"
    val playlists = (connection as? YouTubeMusicConnection.Connected)?.library?.playlists.orEmpty()
    return playlists.firstOrNull {
        it.id.removePrefix("VL") == remoteId.removePrefix("VL")
    }?.title ?: "YouTube Music playlist"
}

data class PlaylistCrossSyncUiState(
    val playlistId: Long? = null,
    val playlistName: String = "Local playlist",
    val remotePlaylistName: String = "YouTube Music playlist",
    val link: CrossSyncPlaylistLink? = null,
    val connected: Boolean = false,
    val animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    val method: CrossSyncMethod = CrossSyncMethod.METHOD_A,
    val runState: PlaylistCrossSyncRunState = PlaylistCrossSyncRunState.Idle,
    val primaryUpdating: Boolean = false,
    val failedDownloads: List<PendingPlaylistTrack> = emptyList(),
)

sealed interface PlaylistCrossSyncRunState {
    data object Idle : PlaylistCrossSyncRunState
    data class Running(val strategy: CrossSyncStrategy) : PlaylistCrossSyncRunState
    data class Complete(val strategy: CrossSyncStrategy, val report: CrossSyncReport) : PlaylistCrossSyncRunState
    data class Error(val message: String) : PlaylistCrossSyncRunState
}

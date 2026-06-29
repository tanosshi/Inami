package com.tanos.inami.feature.library.playlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.common.InamiResult
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.model.toUiState
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistImportLog
import com.tanos.inami.model.Song
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.YouTubeMusicPlaylist
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class PlaylistViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val playerController: PlayerController,
    settingsRepository: SettingsRepository,
    private val youtubeMusicRepository: YouTubeMusicRepository,
    private val streamingRepository: StreamingRepository,
) : ViewModel() {

    val playbackState = playerController.state
    val settings: StateFlow<AppSettings> = settingsRepository.observeSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    val youtubeMusicConnection: StateFlow<YouTubeMusicConnection> = youtubeMusicRepository.connection

    val playlists: StateFlow<UiState<List<Playlist>>> =
        playlistRepository.observePlaylists()
            .map { it.toUiState() }
            .catch { emit(UiState.Error(it.message ?: "Failed to load playlists")) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    private val _detail = MutableStateFlow(PlaylistDetailState())
    val detail: StateFlow<PlaylistDetailState> = _detail.asStateFlow()

    private val _importState = MutableStateFlow<PlaylistImportState>(PlaylistImportState.Idle)
    val importState: StateFlow<PlaylistImportState> = _importState.asStateFlow()

    private val _youtubeMusicDetail = MutableStateFlow(YouTubeMusicPlaylistDetailState())
    val youtubeMusicDetail: StateFlow<YouTubeMusicPlaylistDetailState> = _youtubeMusicDetail.asStateFlow()

    init {
        viewModelScope.launch { youtubeMusicRepository.refreshLibrary() }
    }

    fun refreshYouTubeMusic() {
        viewModelScope.launch { youtubeMusicRepository.refreshLibrary() }
    }

    fun openYouTubeMusicPlaylist(playlist: YouTubeMusicPlaylist) {
        _youtubeMusicDetail.value = YouTubeMusicPlaylistDetailState(playlist = playlist, loading = true)
        viewModelScope.launch {
            youtubeMusicRepository.playlistTracks(playlist.id)
                .onSuccess { tracks ->
                    _youtubeMusicDetail.value = _youtubeMusicDetail.value.copy(
                        tracks = tracks,
                        loading = false,
                        error = null,
                    )
                    resolveThrough(9)
                }
                .onFailure { error ->
                    _youtubeMusicDetail.value = _youtubeMusicDetail.value.copy(
                        loading = false,
                        error = error.message ?: "Could not load this YouTube Music playlist.",
                    )
                }
        }
    }

    fun closeYouTubeMusicPlaylist() {
        _youtubeMusicDetail.value = YouTubeMusicPlaylistDetailState()
    }

    fun onYouTubeMusicVisibleIndex(lastVisibleIndex: Int) {
        resolveThrough(lastVisibleIndex + 10)
    }

    fun playYouTubeMusicTrack(track: RemoteTrack) {
        viewModelScope.launch {
            val spec = _youtubeMusicDetail.value.resolved[track.sourceId] ?: when (
                val result = streamingRepository.resolveToSpec(track)
            ) {
                is InamiResult.Success -> result.data
                is InamiResult.Error -> {
                    _youtubeMusicDetail.value = _youtubeMusicDetail.value.copy(
                        error = result.throwable.message ?: "Could not resolve ${track.title}.",
                    )
                    return@launch
                }
                InamiResult.Loading -> return@launch
            }
            val current = _youtubeMusicDetail.value
            if (track.sourceId !in current.resolved) {
                _youtubeMusicDetail.value = current.copy(
                    resolved = current.resolved + (track.sourceId to spec),
                )
            }
            val state = _youtubeMusicDetail.value
            val resolvedQueue = state.tracks.mapNotNull { state.resolved[it.sourceId] }.toMutableList()
            if (resolvedQueue.none { it.id == spec.id }) resolvedQueue += spec
            val start = resolvedQueue.indexOfFirst { it.id == spec.id }.coerceAtLeast(0)
            playerController.setQueue(resolvedQueue, start)
            playerController.play()
        }
    }

    private fun resolveThrough(index: Int) {
        val state = _youtubeMusicDetail.value
        val targets = state.tracks.take((index + 1).coerceAtMost(state.tracks.size)).filter {
            it.sourceId !in state.resolved && it.sourceId !in state.resolvingIds
        }
        if (targets.isEmpty()) return
        _youtubeMusicDetail.value = state.copy(resolvingIds = state.resolvingIds + targets.map { it.sourceId })
        targets.forEach { track ->
            viewModelScope.launch {
                val spec = (streamingRepository.resolveToSpec(track) as? InamiResult.Success)?.data
                val latest = _youtubeMusicDetail.value
                _youtubeMusicDetail.value = latest.copy(
                    resolved = if (spec == null) latest.resolved else latest.resolved + (track.sourceId to spec),
                    resolvingIds = latest.resolvingIds - track.sourceId,
                )
            }
        }
    }

    fun createPlaylist(name: String, onCreated: (Long) -> Unit = {}) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = playlistRepository.createPlaylist(name.trim())
            onCreated(id)
        }
    }

    fun importPlaylist(name: String, sourceName: String, content: String) {
        if (name.isBlank()) return
        _importState.value = PlaylistImportState.Importing
        viewModelScope.launch {
            runCatching { playlistRepository.importPlaylist(name.trim(), sourceName, content) }
                .onSuccess { (playlistId, log) ->
                    _importState.value = PlaylistImportState.Complete(playlistId, name.trim(), log)
                }
                .onFailure { error ->
                    _importState.value = PlaylistImportState.Error(error.message ?: "Could not import playlist")
                }
        }
    }

    fun reportImportError(message: String) {
        _importState.value = PlaylistImportState.Error(message)
    }

    fun clearImportState() {
        _importState.value = PlaylistImportState.Idle
    }

    fun renamePlaylist(playlistId: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { playlistRepository.renamePlaylist(playlistId, name.trim()) }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch { playlistRepository.deletePlaylist(playlistId) }
    }

    fun addToPlaylist(playlistId: Long, songIds: List<Long>) {
        if (songIds.isEmpty()) return
        viewModelScope.launch { playlistRepository.addToPlaylist(playlistId, songIds) }
    }

    fun removeFromPlaylist(playlistId: Long, songId: Long) {
        viewModelScope.launch { playlistRepository.removeFromPlaylist(playlistId, songId) }
    }

    fun observeDetail(playlistId: Long) {
        _detail.value = PlaylistDetailState(playlistId = playlistId)
        viewModelScope.launch {
            playlistRepository.observePlaylist(playlistId).collect { pl ->
                _detail.value = _detail.value.copy(playlist = pl)
            }
        }
        viewModelScope.launch {
            playlistRepository.observePlaylistTracks(playlistId).collect { tracks ->
                val state = _detail.value
                if (!state.isReordering) {
                    _detail.value = state.copy(tracks = tracks, loaded = true)
                }
            }
        }
    }

    fun moveTrack(fromIndex: Int, toIndex: Int) {
        val state = _detail.value
        val list = state.tracks.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices) return
        list.add(toIndex, list.removeAt(fromIndex))
        _detail.value = state.copy(tracks = list, isReordering = true)
    }

    fun commitReorder() {
        val state = _detail.value
        val playlistId = state.playlistId ?: return
        val order = state.tracks.map { it.id }
        viewModelScope.launch {
            playlistRepository.reorder(playlistId, order)
            _detail.value = _detail.value.copy(isReordering = false)
        }
    }
}

data class PlaylistDetailState(
    val playlistId: Long? = null,
    val playlist: Playlist? = null,
    val tracks: List<Song> = emptyList(),
    val loaded: Boolean = false,
    val isReordering: Boolean = false,
)

data class YouTubeMusicPlaylistDetailState(
    val playlist: YouTubeMusicPlaylist? = null,
    val tracks: List<RemoteTrack> = emptyList(),
    val resolved: Map<String, MediaItemSpec> = emptyMap(),
    val resolvingIds: Set<String> = emptySet(),
    val loading: Boolean = false,
    val error: String? = null,
)

sealed interface PlaylistImportState {
    data object Idle : PlaylistImportState
    data object Importing : PlaylistImportState
    data class Complete(val playlistId: Long, val playlistName: String, val log: PlaylistImportLog) : PlaylistImportState
    data class Error(val message: String) : PlaylistImportState
}

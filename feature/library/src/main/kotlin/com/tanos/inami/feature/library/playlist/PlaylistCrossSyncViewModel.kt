package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.OnlineService
import com.tanos.inami.data.OnlineAccounts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.userMessage
import com.tanos.inami.data.CrossSyncMissingTrackPolicy
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.PendingCrossSyncState
import com.tanos.inami.data.PendingPlaylistTrack
import com.tanos.inami.data.PlaylistChange
import com.tanos.inami.data.PlaylistChangeKind
import com.tanos.inami.data.PlaylistOfflineController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.YouTubeMusicPlaylist
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlaylistCrossSyncViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val crossSyncRepository: CrossSyncRepository,
    private val accounts: OnlineAccounts,
    private val settingsRepository: SettingsRepository,
    private val offlineController: PlaylistOfflineController,
) : ViewModel() {
    private val playlistId = MutableStateFlow<Long?>(null)
    private val linking = MutableStateFlow(false)
    private val chosenService = MutableStateFlow<OnlineService?>(null)
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    val uiState: StateFlow<PlaylistSyncUiState> = playlistId
        .flatMapLatest { id -> id?.let(::observeState) ?: flowOf(PlaylistSyncUiState()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistSyncUiState())

    init {
        viewModelScope.launch { accounts.refreshLibraries() }
    }

    fun load(playlistId: Long) {
        this.playlistId.value = playlistId
    }

    fun turnOn() {
        viewModelScope.launch { settingsRepository.setCrossSyncEnabled(true) }
    }

    fun chooseService(service: OnlineService) {
        chosenService.value = service
    }

    fun syncWith(partner: YouTubeMusicPlaylist) = link { partner }

    fun syncWithNewPlaylist() {
        val name = uiState.value.playlist?.name ?: return
        val service = uiState.value.service
        link { accounts.of(service).createPlaylist(name).getOrThrow() }
    }

    private fun link(partner: suspend () -> YouTubeMusicPlaylist) {
        val id = playlistId.value ?: return
        if (!linking.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                // Leaving the screen halfway must not leave an online playlist that syncs with nothing.
                withContext(NonCancellable) {
                    val online = partner()
                    playlistRepository.linkYouTubeMusicPlaylist(
                        localPlaylistId = id,
                        remotePlaylistId = online.id,
                        missingTrackPolicy = CrossSyncMissingTrackPolicy.SHOW_ONLINE,
                        followOnly = online.isLikedSongs || !online.canEdit,
                    )
                    crossSyncRepository.syncInBackground(id)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _messages.trySend(error.userMessage ?: "Couldn't connect these playlists.")
            } finally {
                linking.value = false
            }
        }
    }

    fun stopSyncing() {
        val id = playlistId.value ?: return
        val single = uiState.value.link?.fromYouTubeMusic == true
        viewModelScope.launch {
            try {
                withContext(NonCancellable) { playlistRepository.unlinkYouTubeMusicPlaylist(id) }
                _messages.trySend(
                    if (single) "Stopped syncing. This is a normal playlist on this phone now."
                    else "Stopped syncing. Both playlists keep their songs.",
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _messages.trySend(error.userMessage ?: "Couldn't stop syncing.")
            }
        }
    }

    fun syncNow() = withPlaylist { crossSyncRepository.syncInBackground(it) }

    fun setKeepOffline(enabled: Boolean) = withPlaylist { offlineController.setKeepOffline(it, enabled) }

    fun retryDownloads() = withPlaylist(offlineController::retryFailed)

    fun retryChanges() = withPlaylist(crossSyncRepository::retryChanges)

    fun settleRemovedOnline(removeHere: Boolean) = withPlaylist { crossSyncRepository.settleRemovedOnline(it, removeHere) }

    private inline fun withPlaylist(action: (Long) -> Unit) {
        playlistId.value?.let(action)
    }

    private data class Songs(
        val saved: Int,
        val total: Int,
        val downloading: Int,
        val failed: List<PendingPlaylistTrack>,
        val changes: List<PlaylistChange>,
        val artwork: List<String>,
    )

    private fun observeState(id: Long): Flow<PlaylistSyncUiState> {
        val songs = combine(
            playlistRepository.observeOnlineRows(id),
            playlistRepository.observeUnavailableSongIds(id),
            playlistRepository.observePendingCrossSyncDownloads(id),
            playlistRepository.observePlaylistChanges().map { all -> all.filter { it.playlistId == id } }.distinctUntilChanged(),
            playlistRepository.observePlaylistTracks(id),
        ) { rows, unavailable, pending, changes, members ->
            Songs(
                saved = rows.count { it.localSongId != null && it.localSongId !in unavailable },
                total = rows.size,
                downloading = pending.count { it.state == PendingCrossSyncState.ACTIVE },
                failed = pending.filter { it.state == PendingCrossSyncState.FAILED },
                changes = changes,
                artwork = planPlaylistRows(members, unavailable, rows, emptyMap(), showOnline = true).rows.coverArtwork(),
            )
        }.flowOn(Dispatchers.Default)
        val activity = combine(crossSyncRepository.status, offlineController.preparing, linking) { status, preparing, busy ->
            Triple(id in status.syncing, status.failures[id], preparing.contains(id) to busy)
        }.distinctUntilChanged()
        return combine(
            combine(playlistRepository.observePlaylist(id), playlistRepository.observeCrossSyncLinks(), ::Pair),
            combine(accounts.connections, chosenService, ::Pair),
            settingsRepository.observeSettings().map { it.crossSyncEnabled }.distinctUntilChanged(),
            songs,
            activity,
        ) { (playlist, links), (connections, chosen), enabled, counts, (syncing, failure, busy) ->
            val link = links.firstOrNull { it.localPlaylistId == id && !it.autoLinked }
            val service = link?.service ?: chosen
                ?: OnlineService.entries.firstOrNull { connections.library(it) != null }
                ?: OnlineService.YOUTUBE_MUSIC
            val account = connections.library(service)?.playlists.orEmpty()
            PlaylistSyncUiState(
                loaded = true,
                playlist = playlist?.copy(artworkUris = counts.artwork.ifEmpty { playlist.artworkUris }),
                link = link,
                partner = link?.let { current -> account.firstOrNull { it.id.sameRemoteId(current.remotePlaylistId) } },
                service = service,
                connection = when (connections[service]) {
                    is YouTubeMusicConnection.Connected -> PlaylistSyncConnection.CONNECTED
                    YouTubeMusicConnection.Loading -> PlaylistSyncConnection.LOADING
                    else -> PlaylistSyncConnection.DISCONNECTED
                },
                enabled = enabled,
                syncing = syncing,
                linking = busy.second,
                preparingDownloads = busy.first,
                failure = failure,
                saved = counts.saved,
                total = counts.total,
                downloading = counts.downloading,
                failedDownloads = counts.failed,
                changes = counts.changes,
                partners = if (link != null) emptyList() else account.filterNot { candidate ->
                    links.any { !it.autoLinked && it.remotePlaylistId.sameRemoteId(candidate.id) }
                },
            )
        }
    }
}

private fun String.sameRemoteId(other: String): Boolean = removePrefix("VL") == other.removePrefix("VL")

enum class PlaylistSyncConnection { LOADING, CONNECTED, DISCONNECTED }

@Immutable
data class PlaylistSyncUiState(
    val loaded: Boolean = false,
    val playlist: Playlist? = null,
    val link: CrossSyncPlaylistLink? = null,
    val partner: YouTubeMusicPlaylist? = null,
    /** The service it syncs with, or the one the user is picking a partner on. */
    val service: OnlineService = OnlineService.YOUTUBE_MUSIC,
    val connection: PlaylistSyncConnection = PlaylistSyncConnection.LOADING,
    val enabled: Boolean = true,
    val syncing: Boolean = false,
    val linking: Boolean = false,
    val preparingDownloads: Boolean = false,
    val failure: String? = null,
    val saved: Int = 0,
    val total: Int = 0,
    val downloading: Int = 0,
    val failedDownloads: List<PendingPlaylistTrack> = emptyList(),
    val changes: List<PlaylistChange> = emptyList(),
    /** Online playlists that are free to sync with, while this one syncs with none. */
    val partners: List<YouTubeMusicPlaylist> = emptyList(),
) {
    val waiting: Int
        get() = changes.count { !it.needsAnswer }
    val removedOnline: List<PlaylistChange>
        get() = changes.filter { it.kind == PlaylistChangeKind.REMOVED_ONLINE }
    val notSent: List<PlaylistChange>
        get() = changes.filter { it.needsAnswer && it.kind != PlaylistChangeKind.REMOVED_ONLINE }
}

enum class PlaylistSyncPhase { OFF, DISCONNECTED, SYNCING, FAILED, NEEDS_ANSWER, SENDING, DOWNLOADING, UP_TO_DATE, NEVER_SYNCED }

/** What the screen leads with: the state that keeps the playlists apart comes first. */
internal fun PlaylistSyncUiState.phase(): PlaylistSyncPhase = when {
    !enabled -> PlaylistSyncPhase.OFF
    syncing -> PlaylistSyncPhase.SYNCING
    // A followed public playlist loads without an account.
    connection == PlaylistSyncConnection.DISCONNECTED && link?.followOnly != true -> PlaylistSyncPhase.DISCONNECTED
    failure != null -> PlaylistSyncPhase.FAILED
    removedOnline.isNotEmpty() || notSent.isNotEmpty() || failedDownloads.isNotEmpty() -> PlaylistSyncPhase.NEEDS_ANSWER
    waiting > 0 -> PlaylistSyncPhase.SENDING
    downloading > 0 || preparingDownloads -> PlaylistSyncPhase.DOWNLOADING
    link?.lastSyncedAtSec == null -> PlaylistSyncPhase.NEVER_SYNCED
    else -> PlaylistSyncPhase.UP_TO_DATE
}

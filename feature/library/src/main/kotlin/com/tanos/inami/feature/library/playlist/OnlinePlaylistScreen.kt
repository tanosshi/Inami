package com.tanos.inami.feature.library.playlist

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.PlaylistOfflineController
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.canOnlyFollow
import com.tanos.inami.feature.library.browse.ArtistPickerHost
import com.tanos.inami.feature.library.browse.rememberArtistCreditOpener
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.OnlineService
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistSort
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.service
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders

internal fun currentOnlinePlaylistState(
    playlistId: String,
    state: YouTubeMusicPlaylistDetailState,
): YouTubeMusicPlaylistDetailState =
    state.takeIf { it.playlist?.id == playlistId }
        ?: YouTubeMusicPlaylistDetailState(loading = true)

@Composable
fun OnlinePlaylistScreen(
    playlistId: String,
    title: String,
    thumbnailUrl: String?,
    onNavigateUp: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    /** The playlist is kept in sync from now on and lives on this phone under the given id. */
    onKeptInSync: (Long) -> Unit = onOpenPlaylist,
    onOpenOnlineArtist: (String) -> Unit = {},
    onOpenOnlineSongProperties: (RemoteTrack) -> Unit = {},
    onOpenCrossSync: (Long) -> Unit = {},
    onOpenSongPicker: () -> Unit = {},
    headerContent: (@Composable (enabled: Boolean) -> Unit)? = null,
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    LaunchedEffect(playlistId) {
        viewModel.openYouTubeMusicPlaylistById(playlistId, title, thumbnailUrl, null)
    }
    val playlistsState by viewModel.playlists.collectAsStateWithLifecycle()
    val availablePlaylists = when (val state = playlistsState) {
        is UiState.Content -> state.data
        else -> emptyList()
    }
    val collectedYtm by viewModel.youtubeMusicDetail.collectAsStateWithLifecycle()
    val ytm = currentOnlinePlaylistState(playlistId, collectedYtm)
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val appSettings by viewModel.settings.collectAsStateWithLifecycle()
    val copy by viewModel.onlineCopy.collectAsStateWithLifecycle()
    val downloadsAvailable = LocalProviders.current.supports(ProviderCapability.DOWNLOAD)
    val hiddenBars by viewModel.hiddenDownloadBars.collectAsStateWithLifecycle()
    val barKey = PlaylistOfflineController.barKey(playlistId = -1L, remotePlaylistId = playlistId)
    val onlineCopies by viewModel.onlineCopies.collectAsStateWithLifecycle()
    val choice by viewModel.onlineChoice.collectAsStateWithLifecycle()
    val connection by viewModel.youtubeMusicConnection.collectAsStateWithLifecycle()
    val library = (connection as? YouTubeMusicConnection.Connected)?.library
    LaunchedEffect(playlistId) { viewModel.resetOnlineChoice() }
    val artistOpener = rememberArtistCreditOpener(onOpenOnlineArtist)
    ArtistPickerHost(artistOpener)
    val undecided = ytm.isAccountLibraryPlaylist && copy.link?.synced != true &&
        onlineCopies.values.none { it.removePrefix("VL") == playlistId.removePrefix("VL") }
    val detail = remember(ytm, copy, playlistId, title, thumbnailUrl) {
        val rows = ytm.tracks.map { track ->
            copy.pending[track.sourceId]?.takeIf { track.sourceId !in copy.songs }?.let { PlaylistDisplayRow.Pending(it) }
                ?: PlaylistDisplayRow.Online(track, copy.songs[track.sourceId])
        }
        PlaylistDetailState(
            playlistId = -1L,
            loaded = true,
            playlist = Playlist(
                id = -1L,
                name = ytm.playlist?.title ?: title,
                createdAtSec = 0L,
                trackCount = ytm.tracks.size,
                customArtworkUri = ytm.playlist?.thumbnailUrl ?: thumbnailUrl,
            ),
            rows = rows,
            onlineTracks = rows.mapNotNull { (it as? PlaylistDisplayRow.Online)?.track },
            pendingTracks = rows.mapNotNull { (it as? PlaylistDisplayRow.Pending)?.item },
            offline = playlistOfflineUi(
                rows = rows,
                savedRows = rows.count { it is PlaylistDisplayRow.Online && it.localSong != null },
                link = copy.link,
                preparing = copy.preparing,
            )?.copy(canKeepOffline = true),
            onlineLoading = ytm.loading,
            onlineError = ytm.error,
        )
    }

    val trackOrder by viewModel.onlineTrackOrder.collectAsStateWithLifecycle()
    val order = remember(trackOrder, detail.rows, playlistId) {
        val known = trackOrder.takeIf { it.playlistKey == playlistId }
        val rowsByTrack = known?.items?.let { detail.rows.associateBy { row -> row.trackId } }
        PlaylistOrderUi(
            sort = known?.sort ?: PlaylistSort(),
            rows = rowsByTrack?.let { rows -> known.items.mapNotNull { rows[it.sourceId] } },
            onSort = { viewModel.sortPlaylist(playlistId, it) },
        )
    }
    val screenStyle = appSettings.libraryDisplay.playlistScreenStyle

    CompositionLocalProvider(LocalPlaylistScreenStyle provides screenStyle) {
    PlaylistBuilderContent(
        contentPadding = contentPadding,
        detail = detail,
        order = order,
        showCovers = appSettings.playlistShowCovers,
        availablePlaylists = availablePlaylists,
        onAddSongToPlaylist = { targetPlaylistId, song ->
            viewModel.addToPlaylist(targetPlaylistId, listOf(song.id))
        },
        onAddOnlineTrackToPlaylist = viewModel::addOnlineTrackToPlaylist,
        onAddMusic = onOpenSongPicker,
        onPlaySelection = viewModel::playSelection,
        onRemoveSelection = { _, onlineTrackIds ->
            viewModel.removeOnlinePlaylistSelection(playlistId, onlineTrackIds)
        },
        onNavigateUp = onNavigateUp,
        onSongClick = {},
        onMoveTrack = { _, _ -> },
        onCommitReorder = {},
        onRemoveFromPlaylist = {},
        onDeletePlaylist = {
            ytm.playlist?.let { playlist ->
                viewModel.deleteYouTubeMusicPlaylist(playlist, onNavigateUp)
            }
        },
        onOpenCrossSync = copy.link
            ?.takeUnless { it.autoLinked }
            ?.let { link -> { onOpenCrossSync(link.localPlaylistId) } },
        offlineActions = PlaylistOfflineActions(
            onKeepOffline = { on ->
                if (on) ytm.playlist?.let(viewModel::keepOnlinePlaylistOffline)
                else copy.playlistId?.let { viewModel.setKeepOffline(it, enabled = false) }
            },
            onRetryFailed = { copy.playlistId?.let(viewModel::retryFailedDownloads) },
            onOpenSync = { copy.playlistId?.let(onOpenCrossSync) },
            barHidden = hiddenBars?.contains(barKey) != false,
            onHideBar = { viewModel.hideDownloadBar(barKey) },
        ).takeIf { downloadsAvailable },
        notices = viewModel.notices,
        onRetryPendingTrack = viewModel::retryPendingCrossSyncTrack,
        onRemovePendingTrack = viewModel::removePendingCrossSyncTrack,
        onOnlineTrackClick = viewModel::playYouTubeMusicTrack,
        onRenamePlaylist = {},
        onSetCover = {},
        songActions = SongSheetActions(
            onPlaySongNext = {},
            onPlayOnlineNext = viewModel::playOnlineTrackNext,
            onRecycleSong = {},
            onDownload = viewModel::downloadOnlinePlaylistTracks.takeIf { downloadsAvailable },
            onGoToArtist = artistOpener::open,
            onGoToAlbum = {},
            onSongProperties = {},
            onOnlineProperties = onOpenOnlineSongProperties,
        ),
        playingSongId = playbackState.currentSong?.id,
        isRefreshing = ytm.refreshing,
        onRefresh = viewModel::refreshYouTubeMusicPlaylist,
        isOnlineOnly = true,
        onlineService = OnlineService.ofPlaylist(playlistId),
        onPlayAllOverride = viewModel::playYouTubeMusicAll,
        onShuffleAllOverride = viewModel::playYouTubeMusicShuffled,
        choice = if (undecided || headerContent != null) {
            { enabled ->
                headerContent?.invoke(enabled && choice.running == null)
                if (undecided) OnlinePlaylistChoice(
                    service = OnlineService.ofPlaylist(playlistId),
                    ui = choice,
                    followOnly = library?.canOnlyFollow(playlistId) == true,
                    syncOn = appSettings.crossSyncEnabled,
                    onDecide = { decision ->
                        val open = when (decision) {
                            OnlinePlaylistDecision.SYNC -> onKeptInSync
                            OnlinePlaylistDecision.COPY -> onOpenPlaylist
                        }
                        ytm.playlist?.let { viewModel.decideOnlinePlaylist(it, decision, open) }
                    },
                    enabled = enabled,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp),
                )
            }
        } else {
            null
        },
        onlinePlaylistCanDelete = ytm.isAccountLibraryPlaylist &&
            library?.playlists?.none { it.isLikedSongs && it.id.removePrefix("VL") == playlistId.removePrefix("VL") } != false,
        onlinePlaylistInLibrary = ytm.isInLibrary.takeUnless { ytm.isAccountLibraryPlaylist },
        onlinePlaylistLibraryUpdating = ytm.libraryUpdating,
        onToggleOnlinePlaylistLibrary = viewModel::toggleYouTubeMusicPlaylistLibrary,
        shareLink = onlinePlaylistLink(playlistId),
        modifier = modifier,
    )
    }
}

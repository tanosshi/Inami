package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.service
import com.tanos.inami.model.OnlineService
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.canOnlyFollow
import com.tanos.inami.designsystem.util.keyedUniquely
import com.tanos.inami.data.PlaylistOfflineController
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.Flow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import com.tanos.inami.designsystem.artwork.coverModel

import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.designsystem.InamiMotion
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Sync
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import com.tanos.inami.model.DownloadState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.feature.library.browse.ArtistPickerHost
import com.tanos.inami.feature.library.browse.EmptyState
import com.tanos.inami.feature.library.browse.FavouritesViewModel
import com.tanos.inami.feature.library.browse.LoadingState
import com.tanos.inami.feature.library.browse.InamiFastScrollbar
import com.tanos.inami.feature.library.browse.SelectionRun
import com.tanos.inami.feature.library.browse.animateSelectionRunCorners
import com.tanos.inami.feature.library.browse.rememberArtistCreditOpener
import com.tanos.inami.feature.library.browse.selectionRun
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.SpotifyPlaylistLink
import com.tanos.inami.model.Song
import com.tanos.inami.data.ResolveLogEntry
import com.tanos.inami.data.MissingSongRecoveryState
import com.tanos.inami.model.RemoteTrack
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import com.tanos.inami.model.PlaylistScreenStyle
import com.tanos.inami.model.PlaylistSort
import kotlin.math.roundToInt


@Composable
fun PlaylistBuilderScreen(
    playlistId: Long,
    onNavigateUp: () -> Unit,
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onPlaySongInPlaylist: ((tracks: List<Song>, songId: Long) -> Unit)? = null,
    onShufflePlaylistTracks: ((tracks: List<Song>) -> Unit)? = null,
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenOnlineArtist: (String) -> Unit = {},
    onOpenSongProperties: (Long) -> Unit = {},
    onOpenOnlineSongProperties: (RemoteTrack) -> Unit = {},
    onOpenCrossSync: (Long) -> Unit = {},
    onOpenSongPicker: () -> Unit = {},
    headerContent: (@Composable (enabled: Boolean) -> Unit)? = null,
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    LaunchedEffect(playlistId) { viewModel.observeDetail(playlistId) }
    val collectedDetail by viewModel.detail.collectAsStateWithLifecycle()
    val detail = if (collectedDetail.playlistId == playlistId) {
        collectedDetail
    } else {
        PlaylistDetailState(playlistId = playlistId)
    }
    val playlistsState by viewModel.playlists.collectAsStateWithLifecycle()
    val availablePlaylists = when (val state = playlistsState) {
        is UiState.Content -> state.data.filterNot { it.id == playlistId }
        else -> emptyList()
    }
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val appSettings by viewModel.settings.collectAsStateWithLifecycle()
    val recommendations by viewModel.recommendations.collectAsStateWithLifecycle()
    val resolveLogs by viewModel.resolveLogs.collectAsStateWithLifecycle()
    val resolveEnginesAvailable = appSettings.streamingEnabled || appSettings.soulseekEnabled
    val playCounts by remember(playlistId) { viewModel.autoPlaylistPlayCounts(playlistId) }
        .collectAsStateWithLifecycle(emptyMap())
    val screenStyle = appSettings.libraryDisplay.playlistScreenStyle
    val downloadsAvailable = LocalProviders.current.supports(ProviderCapability.DOWNLOAD)
    val hiddenBars by viewModel.hiddenDownloadBars.collectAsStateWithLifecycle()
    val barKey = PlaylistOfflineController.barKey(playlistId, detail.crossSyncLink?.remotePlaylistId)
    val mixed = remember(detail.rows) { detail.rows.any { it !is PlaylistDisplayRow.Local } }
    val playlistKey = playlistId.toString()
    val rowOrder by viewModel.rowOrder.collectAsStateWithLifecycle()
    val orderKnown = rowOrder.playlistKey == playlistKey
    val order = remember(rowOrder, playlistKey) {
        PlaylistOrderUi(
            sort = rowOrder.sort.takeIf { orderKnown } ?: PlaylistSort(),
            rows = rowOrder.items.takeIf { orderKnown },
            onSort = { viewModel.sortPlaylist(playlistKey, it) },
        )
    }
    val artistOpener = rememberArtistCreditOpener { name ->
        viewModel.openArtist(name, onFound = onOpenArtist, onMissing = { onOpenOnlineArtist(name) })
    }
    ArtistPickerHost(artistOpener)

    CompositionLocalProvider(
        LocalAutoPlaylistPlays provides playCounts,
        LocalPlaylistScreenStyle provides screenStyle,
    ) {
    PlaylistBuilderContent(
        choice = headerContent,
        // Songs appear in their remembered order at once instead of jumping into it.
        detail = if (orderKnown) detail else detail.copy(loaded = false),
        order = order,
        contentPadding = contentPadding,
        showCovers = appSettings.playlistShowCovers,
        availablePlaylists = availablePlaylists,
        onAddSongToPlaylist = { targetPlaylistId, song ->
            viewModel.addToPlaylist(targetPlaylistId, listOf(song.id))
        },
        onAddOnlineTrackToPlaylist = viewModel::addOnlineTrackToPlaylist,
        onAddMusic = onOpenSongPicker,
        onPlaySelection = viewModel::playSelection,
        onRemoveSelection = { localSongIds, onlineTrackIds ->
            viewModel.removeSelection(playlistId, localSongIds, onlineTrackIds)
        },
        onNavigateUp = onNavigateUp,
        onSongClick = { songId ->
            if (detail.rows.any { it !is PlaylistDisplayRow.Local }) {
                viewModel.playMixed(songId)
            } else {
                val playable = (order.rows?.songs() ?: detail.tracks).filterNot { it.id in detail.unavailableSongIds }
                onPlaySongInPlaylist?.invoke(playable, songId) ?: onSongClick(songId)
            }
        },
        onRecoverMissingSong = viewModel::recoverMissingSong.takeIf { LocalProviders.current.supports(ProviderCapability.DOWNLOAD) },
        // Online rows only render while streaming is on, so the swap would hide the song otherwise.
        onAddMissingAsOnline = viewModel::addMissingSongAsOnlineEntry.takeIf { appSettings.streamingEnabled },
        onDismissRecovery = viewModel::dismissMissingSongRecovery,
        isRefreshing = detail.refreshing,
        onRefresh = { viewModel.refreshDetail(playlistId) },
        onShufflePlaylistTracks = onShufflePlaylistTracks,
        onMoveTrack = viewModel::moveTrack,
        onCommitReorder = viewModel::commitReorder,
        onRemoveFromPlaylist = { viewModel.removeFromPlaylist(playlistId, it) },
        onOpenCrossSync = if (playlistSyncAvailable(detail.crossSyncLink, appSettings.streamingEnabled)) {
            { onOpenCrossSync(playlistId) }
        } else {
            null
        },
        offlineActions = PlaylistOfflineActions(
            onKeepOffline = { viewModel.setKeepOffline(playlistId, it) },
            onRetryFailed = { viewModel.retryFailedDownloads(playlistId) },
            onOpenSync = { onOpenCrossSync(playlistId) },
            barHidden = hiddenBars?.contains(barKey) != false,
            onHideBar = { viewModel.hideDownloadBar(barKey) },
        ).takeIf { downloadsAvailable },
        notices = viewModel.notices,
        streamingEnabled = appSettings.streamingEnabled,
        onPlayAllOverride = { viewModel.playMixed() }.takeIf { mixed },
        onShuffleAllOverride = { viewModel.playMixed(shuffled = true) }.takeIf { mixed },
        onDeletePlaylist = {
            viewModel.deletePlaylist(playlistId, onNavigateUp)
        },
        onOnlineTrackClick = viewModel::playYouTubeMusicTrack,
        onRetryPendingTrack = viewModel::retryPendingCrossSyncTrack,
        onRemovePendingTrack = viewModel::removePendingCrossSyncTrack,
        onRenamePlaylist = { name -> viewModel.renamePlaylist(playlistId, name) },
        onSetCover = { uri -> viewModel.setPlaylistCover(playlistId, uri) },
        songActions = SongSheetActions(
            onPlaySongNext = viewModel::playSongNext,
            onPlayOnlineNext = viewModel::playOnlineTrackNext,
            onRecycleSong = viewModel::recycleSong,
            onDownload = { tracks: List<RemoteTrack> -> viewModel.downloadTracks(playlistId, tracks) }.takeIf { downloadsAvailable },
            onGoToArtist = artistOpener::open,
            onGoToAlbum = { song -> viewModel.openAlbumFor(song, onOpenAlbum) },
            onSongProperties = onOpenSongProperties,
            onOnlineProperties = onOpenOnlineSongProperties,
        ),
        playingSongId = playbackState.currentSong?.id,
        recommendations = recommendations,
        onLoadRecommendations = viewModel::loadRecommendations,
        onRefreshRecommendations = viewModel::refreshPlaylistRecommendations,
        onPlayRecommendation = viewModel::playRecommendation,
        onAddRecommendation = viewModel::addRecommendation,
        onDismissRecommendationMessage = viewModel::dismissRecommendationMessage,
        resolveLogs = resolveLogs,
        onResolveNotFound = detail.playlist?.importLog
            ?.takeIf { it.notFound.isNotEmpty() && resolveEnginesAvailable }
            ?.let { log -> { viewModel.startResolveNotFound(playlistId, log) } },
        shareLink = detail.crossSyncLink?.let { onlinePlaylistLink(it.remotePlaylistId) }
            ?: detail.spotifyLink?.let { spotifyPlaylistLink(it.spotifyPlaylistId) },
        modifier = modifier,
    )
    }
}

private val LocalAutoPlaylistPlays = compositionLocalOf { emptyMap<String, Int>() }

private fun StringBuilder.appendPlays(plays: Int?) {
    if (plays == null) return
    append(if (plays == 1) "1 play · " else "$plays plays · ")
}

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

/** Any playlist of the user can start to sync; the stand-in of an opened online playlist already is the online one. */
internal fun playlistSyncAvailable(link: com.tanos.inami.data.CrossSyncPlaylistLink?, streamingEnabled: Boolean): Boolean =
    if (link == null) streamingEnabled else !link.autoLinked

internal data class SongSheetActions(
    val onPlaySongNext: (Song) -> Unit,
    val onPlayOnlineNext: (RemoteTrack) -> Unit,
    val onRecycleSong: (Long) -> Unit,
    /** Saves online songs in the preferred format; null when this version can't download. */
    val onDownload: ((List<RemoteTrack>) -> Unit)?,
    val onGoToArtist: (credit: String) -> Unit,
    val onGoToAlbum: (Song) -> Unit,
    val onSongProperties: (Long) -> Unit,
    val onOnlineProperties: (RemoteTrack) -> Unit,
)

@Composable
private fun PlaylistBuilderContent(
    choice: (@Composable (enabled: Boolean) -> Unit)? = null,
    detail: PlaylistDetailState,
    order: PlaylistOrderUi? = null,
    contentPadding: PaddingValues = PaddingValues(),
    showCovers: Boolean,
    songActions: SongSheetActions,
    onRenamePlaylist: (String) -> Unit,
    onSetCover: (String?) -> Unit,
    availablePlaylists: List<Playlist>,
    onAddSongToPlaylist: (Long, Song) -> Unit,
    onAddOnlineTrackToPlaylist: (Long, RemoteTrack) -> Unit,
    onAddMusic: () -> Unit,
    onPlaySelection: (List<Song>, List<RemoteTrack>) -> Unit,
    onRemoveSelection: (Set<Long>, Set<String>) -> Unit,
    onNavigateUp: () -> Unit,
    onSongClick: (Long) -> Unit,
    onMoveTrack: (Int, Int) -> Unit,
    onCommitReorder: () -> Unit,
    onRemoveFromPlaylist: (Long) -> Unit,
    onDeletePlaylist: () -> Unit,
    onOpenCrossSync: (() -> Unit)? = null,
    onOnlineTrackClick: (RemoteTrack) -> Unit,
    onRetryPendingTrack: (com.tanos.inami.data.PendingPlaylistTrack, com.tanos.inami.data.CrossSyncRetry) -> Unit = { _, _ -> },
    onRemovePendingTrack: (com.tanos.inami.data.PendingPlaylistTrack) -> Unit = {},
    playingSongId: Long? = null,
    isOnlineOnly: Boolean = false,
    onlineService: OnlineService = detail.crossSyncLink?.service ?: OnlineService.YOUTUBE_MUSIC,
    onPlayAllOverride: (() -> Unit)? = null,
    onShuffleAllOverride: (() -> Unit)? = null,
    onShufflePlaylistTracks: ((tracks: List<Song>) -> Unit)? = null,
    offlineActions: PlaylistOfflineActions? = null,
    notices: Flow<String> = emptyFlow(),
    streamingEnabled: Boolean = true,
    onlinePlaylistCanDelete: Boolean = false,
    onlinePlaylistInLibrary: Boolean? = null,
    onlinePlaylistLibraryUpdating: Boolean = false,
    onToggleOnlinePlaylistLibrary: () -> Unit = {},
    resolveLogs: List<ResolveLogEntry> = emptyList(),
    onResolveNotFound: (() -> Unit)? = null,
    onRecoverMissingSong: ((Song) -> Unit)? = null,
    onAddMissingAsOnline: ((Song) -> Unit)? = null,
    onDismissRecovery: (Long) -> Unit = {},
    recommendations: PlaylistRecommendationsUi = PlaylistRecommendationsUi(),
    onLoadRecommendations: () -> Unit = {},
    onRefreshRecommendations: () -> Unit = {},
    onPlayRecommendation: (RemoteTrack) -> Unit = {},
    onAddRecommendation: (RemoteTrack) -> Unit = {},
    onDismissRecommendationMessage: () -> Unit = {},
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    shareLink: PlaylistLink? = null,
    modifier: Modifier = Modifier,
) {
    var missingSongOptions by remember { mutableStateOf<Song?>(null) }
    val orderedRows = order?.rows ?: detail.rows
    val playableTracks = remember(order?.rows, detail.tracks, detail.unavailableSongIds) {
        val songs = order?.rows?.songs() ?: detail.tracks
        if (detail.unavailableSongIds.isEmpty()) songs else songs.filterNot { it.id in detail.unavailableSongIds }
    }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    var showImportLog by remember { mutableStateOf(false) }
    var showResolveLogs by remember { mutableStateOf(false) }
    var songOptions by remember { mutableStateOf<Song?>(null) }
    var onlineOptions by remember { mutableStateOf<RemoteTrack?>(null) }
    var playlistPickerSong by remember { mutableStateOf<Song?>(null) }
    var playlistPickerOnlineTrack by remember { mutableStateOf<RemoteTrack?>(null) }
    var showSelectionPlaylistPicker by remember { mutableStateOf(false) }
    var showRemoveSelectionConfirmation by remember { mutableStateOf(false) }
    var selectedSongIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var selectedOnlineTrackIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedPendingIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingOptions by remember { mutableStateOf<PendingPlaylistTrackItem?>(null) }
    var retryItems by remember { mutableStateOf<List<PendingPlaylistTrackItem>>(emptyList()) }
    var showRename by remember { mutableStateOf(false) }
    var showCoverPicker by remember { mutableStateOf(false) }
    var showShareOptions by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val selectedSongs = detail.tracks.filter { it.id in selectedSongIds }
    val selectedOnlineTracks = detail.onlineTracks.filter { it.sourceId in selectedOnlineTrackIds }
    val selectedPending = detail.pendingTracks.filter { it.pending.downloadId in selectedPendingIds }
    val selectionCount = selectedSongIds.size + selectedOnlineTrackIds.size + selectedPendingIds.size
    val selectionActive = selectionCount > 0
    val snackbars = remember { SnackbarHostState() }
    LaunchedEffect(notices) { notices.collect { snackbars.showSnackbar(it) } }
    val allSelectableCount = detail.tracks.size + detail.onlineTracks.size + detail.pendingTracks.size
    val allSelected = allSelectableCount > 0 && selectionCount == allSelectableCount

    val motion = InamiMotion.current
    // Someone else's online playlist can't be edited, only the user's own list of it.
    val canRemoveSongs = !isOnlineOnly || onlinePlaylistCanDelete
    val savedTrackIds = remember(detail.rows) {
        detail.rows.mapNotNullTo(HashSet()) { row -> (row as? PlaylistDisplayRow.Online)?.takeIf { it.localSong != null }?.track?.sourceId }
    }

    LaunchedEffect(detail.playlistId, detail.tracks.size, detail.onlineTracks.size, detail.pendingTracks.size) {
        onLoadRecommendations()
    }

    fun clearSelection() {
        selectedSongIds = emptySet()
        selectedOnlineTrackIds = emptySet()
        selectedPendingIds = emptySet()
    }

    LaunchedEffect(detail.pendingTracks) {
        selectedPendingIds = selectedPendingIds.intersect(
            detail.pendingTracks.mapTo(hashSetOf()) { it.pending.downloadId },
        )
    }
    LaunchedEffect(detail.tracks, detail.onlineTracks) {
        selectedSongIds = selectedSongIds.intersect(detail.tracks.mapTo(hashSetOf(), Song::id))
        selectedOnlineTrackIds = selectedOnlineTrackIds.intersect(
            detail.onlineTracks.mapTo(hashSetOf(), RemoteTrack::sourceId),
        )
    }
    BackHandler(enabled = selectionActive) { clearSelection() }
    // Selecting pauses the playlist's order, so rows never move under the user's finger mid-selection.
    var frozenRows by remember { mutableStateOf<List<PlaylistDisplayRow>?>(null) }
    LaunchedEffect(selectionActive) { frozenRows = if (selectionActive) orderedRows else null }
    val shownRows = frozenRows ?: orderedRows
    val coverModel = remember(detail.playlist, detail.rows) { detail.playlist?.let { playlistCoverModel(it, detail.rows) } }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            onSetCover(uri.toString())
        }
        showCoverPicker = false
    }

    val screenStyle = LocalPlaylistScreenStyle.current
    val immersive = screenStyle.immersive
    val headerCollapse = remember { mutableFloatStateOf(0f) }
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val layoutDirection = LocalLayoutDirection.current
    val barFill = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(
        modifier = modifier,
        snackbarHost = {
            SnackbarHost(snackbars, Modifier.padding(bottom = contentPadding.calculateBottomPadding()))
        },
        topBar = {
            AnimatedContent(
                targetState = selectionActive,
                transitionSpec = { fadeIn(motion.fastEffects()) togetherWith fadeOut(motion.fastEffects()) },
                label = "playlistSelectionHeader",
                modifier = if (immersive) {
                    Modifier.drawBehind {
                        drawRect(barFill, alpha = if (selectionActive) 1f else headerCollapse.floatValue)
                    }
                } else {
                    Modifier
                },
            ) { selecting ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selecting) {
                        Text(
                            text = "$selectionCount selected",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f).padding(start = 12.dp),
                        )
                        InamiTooltip("Select all songs") {
                            IconButton(
                                onClick = {
                                    selectedSongIds = detail.tracks.mapTo(hashSetOf(), Song::id)
                                    selectedOnlineTrackIds = detail.onlineTracks.mapTo(hashSetOf(), RemoteTrack::sourceId)
                                    selectedPendingIds = detail.pendingTracks.mapTo(hashSetOf()) { it.pending.downloadId }
                                },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    imageVector = if (allSelected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                    contentDescription = "Select all songs",
                                )
                            }
                        }
                        InamiTooltip("Close selection") {
                            IconButton(onClick = ::clearSelection, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Filled.Close, contentDescription = "Close selection")
                            }
                        }
                    } else {
                        InamiTooltip("Back") {
                            IconButton(
                                onClick = onNavigateUp,
                                shapes = IconButtonDefaults.shapes(),
                                colors = if (immersive) {
                                    IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                                    )
                                } else {
                                    IconButtonDefaults.iconButtonColors()
                                },
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                        if (immersive) {
                            Text(
                                text = detail.playlist?.name.orEmpty(),
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 8.dp, end = 16.dp)
                                    .graphicsLayer { alpha = headerCollapse.floatValue },
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize()) {
        val bodyPadding = if (immersive) {
            PaddingValues(
                start = innerPadding.calculateStartPadding(layoutDirection),
                end = innerPadding.calculateEndPadding(layoutDirection),
                bottom = innerPadding.calculateBottomPadding(),
            )
        } else {
            innerPadding
        }
        val content = Modifier.padding(bodyPadding).fillMaxSize()
        val staticContent = content.padding(bottom = contentPadding.calculateBottomPadding())
        when {
            !detail.loaded -> LoadingState(staticContent)
            detail.playlist == null -> EmptyState(
                message = "Playlist unavailable",
                hint = "This playlist may have been removed.",
                modifier = staticContent,
            )
            else -> PlaylistTrackList(
                playlist = detail.playlist,
                headerTopInset = if (immersive) statusBarTop + PlaylistTopBarHeight else 0.dp,
                onHeaderCollapse = if (immersive) {
                    { fraction -> headerCollapse.floatValue = fraction }
                } else {
                    null
                },
                rows = shownRows,
                order = order,
                artworkModel = coverModel,
                tracks = detail.tracks,
                showCovers = showCovers,
                onlineTracks = detail.onlineTracks,
                pendingTracks = detail.pendingTracks,
                offline = detail.offline,
                offlineActions = offlineActions,
                choice = choice,
                source = onlineService.takeIf { isOnlineOnly || detail.crossSyncLink?.let { it.synced && it.fromYouTubeMusic } == true },
                movesRows = detail.movesRows,
                onlineError = detail.onlineError,
                recommendations = recommendations,
                onRecommendationPlay = onPlayRecommendation,
                onRecommendationAdd = onAddRecommendation,
                onRecommendationsRefresh = onRefreshRecommendations,
                onDismissRecommendationMessage = onDismissRecommendationMessage,
                onlineLoading = detail.onlineLoading,
                contentPadding = contentPadding,
                onRetryPendingTrack = { item -> retryItems = listOf(item) },
                onRemovePendingTrack = onRemovePendingTrack,
                onPendingOptions = { pendingOptions = it },
                pendingPlayable = streamingEnabled,
                selectedPendingIds = selectedPendingIds,
                onTogglePendingSelection = { downloadId ->
                    selectedPendingIds = if (downloadId in selectedPendingIds) {
                        selectedPendingIds - downloadId
                    } else {
                        selectedPendingIds + downloadId
                    }
                },
                unavailableSongIds = detail.unavailableSongIds,
                recoveries = detail.recoveries,
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
                onPlay = onPlayAllOverride ?: fun() {
                    playableTracks.firstOrNull()?.let { onSongClick(it.id) }
                        ?: detail.onlineTracks.firstOrNull()?.let(onOnlineTrackClick)
                },
                onShuffle = onShuffleAllOverride ?: fun() {
                    if (playableTracks.isNotEmpty() && onShufflePlaylistTracks != null) {
                        onShufflePlaylistTracks(playableTracks)
                        return
                    }
                    playableTracks.randomOrNull()?.let { onSongClick(it.id) }
                        ?: detail.onlineTracks.randomOrNull()?.let(onOnlineTrackClick)
                },
                onAddMusic = onAddMusic,
                onDelete = { showDeleteConfirmation = true },
                onShowImportLog = { showImportLog = true },
                onShowResolveLogs = { showResolveLogs = true },
                hasResolveLogs = resolveLogs.isNotEmpty(),
                spotifyLink = detail.spotifyLink,
                spotifySyncProgress = detail.spotifySyncProgress,
                onlinePlaylistInLibrary = onlinePlaylistInLibrary,
                onlinePlaylistLibraryUpdating = onlinePlaylistLibraryUpdating,
                onToggleOnlinePlaylistLibrary = onToggleOnlinePlaylistLibrary,
                onMove = onMoveTrack,
                onDrop = onCommitReorder,
                onRemove = onRemoveFromPlaylist,
                onSongClick = { songId ->
                    if (songId in detail.unavailableSongIds) {
                        missingSongOptions = detail.tracks.firstOrNull { it.id == songId }
                    } else {
                        onSongClick(songId)
                    }
                },
                onOnlineTrackClick = onOnlineTrackClick,
                onSongOptions = { song ->
                    if (song.id in detail.unavailableSongIds) missingSongOptions = song else songOptions = song
                },
                onOnlineOptions = { onlineOptions = it },
                onChangeCover = { showCoverPicker = true },
                onRename = { showRename = true },
                onShare = { showShareOptions = true },
                onOpenCrossSync = onOpenCrossSync,
                onlinePlaylistCanDelete = onlinePlaylistCanDelete,
                playingSongId = playingSongId,
                isOnlineOnly = isOnlineOnly,
                selectionActive = selectionActive,
                selectedSongIds = selectedSongIds,
                selectedOnlineTrackIds = selectedOnlineTrackIds,
                onToggleSongSelection = { songId ->
                    selectedSongIds = if (songId in selectedSongIds) {
                        selectedSongIds - songId
                    } else {
                        selectedSongIds + songId
                    }
                },
                onToggleOnlineTrackSelection = { sourceId ->
                    selectedOnlineTrackIds = if (sourceId in selectedOnlineTrackIds) {
                        selectedOnlineTrackIds - sourceId
                    } else {
                        selectedOnlineTrackIds + sourceId
                    }
                },
                modifier = content,
            )
        }
        AnimatedSelectionActionBar(
            visible = selectionActive,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = contentPadding.calculateBottomPadding()),
        ) {
            SelectionActionBar(
                selectedCount = selectionCount,
                onClear = ::clearSelection,
                actions = buildList {
                    // A song that downloads, or failed to, still plays online.
                    val selectedTracks = selectedOnlineTracks + selectedPending.map { it.pending.remoteTrack }
                    val stopped = selectedPending.filter { it.isStopped }
                    add(
                        SelectionAction("Play", Icons.Filled.PlayArrow) {
                            onPlaySelection(selectedSongs.filterNot { it.id in detail.unavailableSongIds }, selectedTracks)
                            clearSelection()
                        },
                    )
                    val downloadable = selectedOnlineTracks.filterNot { it.sourceId in savedTrackIds }
                    if (songActions.onDownload != null && downloadable.isNotEmpty()) {
                        add(
                            SelectionAction("Download", Icons.Filled.Download) {
                                songActions.onDownload.invoke(downloadable)
                                clearSelection()
                            },
                        )
                    }
                    if (stopped.isNotEmpty()) {
                        add(SelectionAction("Retry downloads", Icons.Filled.Refresh) { retryItems = stopped })
                    }
                    add(
                        SelectionAction("Add to playlist", Icons.AutoMirrored.Filled.PlaylistAdd) {
                            showSelectionPlaylistPicker = true
                        },
                    )
                    add(
                        SelectionAction("Share", Icons.Filled.Share) {
                            sharePlaylistSelection(context, selectedSongs, selectedTracks)
                            clearSelection()
                        },
                    )
                    if (canRemoveSongs) {
                        add(
                            SelectionAction("Remove", Icons.Filled.RemoveCircleOutline) {
                                showRemoveSelectionConfirmation = true
                            },
                        )
                    }
                },
            )
        }
        }
    }

    val backendPolicy = com.tanos.inami.app.LocalBackendUiPolicy.current
    songOptions?.let { song ->
        SongOptionsSheet(
            title = song.title,
            subtitle = song.artist.takeIf { it.isNotBlank() },
            tertiary = song.album.takeIf { it.isNotBlank() },
            artworkModel = song.artworkUri,
            options = listOf(
                SheetOption("Play", Icons.Filled.PlayArrow) { onSongClick(song.id) },
                SheetOption("Play next", Icons.AutoMirrored.Filled.QueueMusic) { songActions.onPlaySongNext(song) },
                SheetOption("Add to playlist", Icons.AutoMirrored.Filled.PlaylistAdd) { playlistPickerSong = song },
                SheetOption("Go to artist", Icons.Filled.Person) { songActions.onGoToArtist(song.artist) },
                SheetOption("Go to album", Icons.Filled.Album) { songActions.onGoToAlbum(song) },
                SheetOption("Remove from playlist", Icons.Filled.RemoveCircleOutline) { onRemoveFromPlaylist(song.id) },
                SheetOption("Show properties", Icons.Filled.Info) { songActions.onSongProperties(song.id) }.takeIf { backendPolicy.localFiles },
                SheetOption("Select", Icons.Filled.CheckCircle) { selectedSongIds = selectedSongIds + song.id },
                SheetOption("Delete", Icons.Filled.DeleteOutline) { songActions.onRecycleSong(song.id) }
                    .takeIf { backendPolicy.recycleSongs },
                SheetOption("Share", Icons.Filled.Share) { shareSongFile(context, song) }.takeIf { backendPolicy.localFiles },
            ).filterNotNull(),
            onDismiss = { songOptions = null },
        )
    }

    missingSongOptions?.let { song ->
        val recovery = detail.recoveries[song.id]
        SongOptionsSheet(
            title = song.title,
            subtitle = song.artist.takeIf { it.isNotBlank() },
            tertiary = missingSongStatusText(recovery),
            artworkModel = song.artworkUri,
            options = buildList {
                if (onRecoverMissingSong != null && backendPolicy.localFiles && !recovery.isRecovering) {
                    val label = if (recovery is MissingSongRecoveryState.Failed) {
                        "Try re-downloading again"
                    } else {
                        "Re-download and add back"
                    }
                    add(SheetOption(label, Icons.Filled.Download) { onRecoverMissingSong(song) })
                }
                if (onAddMissingAsOnline != null && !recovery.isRecovering) {
                    add(SheetOption("Add as online entry", Icons.Filled.Cloud) { onAddMissingAsOnline(song) })
                }
                if (song.artist.isNotBlank()) {
                    add(SheetOption("Go to artist", Icons.Filled.Person) { songActions.onGoToArtist(song.artist) })
                }
                add(SheetOption("Select", Icons.Filled.CheckCircle) { selectedSongIds = selectedSongIds + song.id })
                add(
                    SheetOption("Remove from playlist", Icons.Filled.RemoveCircleOutline) {
                        onDismissRecovery(song.id)
                        onRemoveFromPlaylist(song.id)
                    },
                )
            },
            onDismiss = { missingSongOptions = null },
        )
    }

    pendingOptions?.let { item ->
        val track = item.pending.remoteTrack
        SongOptionsSheet(
            title = track.title,
            subtitle = track.artist ?: track.service.label,
            tertiary = if (item.isStopped) item.failureReason else null,
            artworkModel = track.thumbnailUrl,
            options = buildList {
                if (item.isStopped) add(SheetOption("Retry download", Icons.Filled.Refresh) { retryItems = listOf(item) })
                if (streamingEnabled) add(SheetOption("Play online", Icons.Filled.PlayArrow) { onOnlineTrackClick(track) })
                track.artist?.takeIf { it.isNotBlank() }?.let { artist ->
                    add(SheetOption("Go to artist", Icons.Filled.Person) { songActions.onGoToArtist(artist) })
                }
                add(SheetOption("Select", Icons.Filled.CheckCircle) {
                    selectedPendingIds = selectedPendingIds + item.pending.downloadId
                })
                add(
                    SheetOption(if (item.isStopped) "Dismiss error" else "Stop download", Icons.Filled.Close) {
                        onRemovePendingTrack(item.pending)
                    },
                )
                if (canRemoveSongs) {
                    add(SheetOption("Remove from playlist", Icons.Filled.RemoveCircleOutline) {
                        onRemovePendingTrack(item.pending)
                        onRemoveSelection(emptySet(), setOf(track.sourceId))
                    })
                }
            },
            onDismiss = { pendingOptions = null },
        )
    }

    if (retryItems.isNotEmpty()) {
        PendingRetrySheet(
            items = retryItems,
            onRetry = { retry ->
                retryItems.forEach { onRetryPendingTrack(it.pending, retry) }
                retryItems = emptyList()
                clearSelection()
            },
            onDismiss = { retryItems = emptyList() },
        )
    }

    onlineOptions?.let { track ->
        SongOptionsSheet(
            title = track.title,
            subtitle = track.artist ?: track.service.label,
            tertiary = null,
            artworkModel = track.thumbnailUrl,
            options = buildList {
                add(SheetOption("Play", Icons.Filled.PlayArrow) { onOnlineTrackClick(track) })
                if (songActions.onDownload != null && track.sourceId !in savedTrackIds) {
                    add(SheetOption("Download", Icons.Filled.Download) { songActions.onDownload.invoke(listOf(track)) })
                }
                add(SheetOption("Play next", Icons.AutoMirrored.Filled.QueueMusic) { songActions.onPlayOnlineNext(track) })
                add(SheetOption("Add to playlist", Icons.AutoMirrored.Filled.PlaylistAdd) { playlistPickerOnlineTrack = track })
                track.artist?.takeIf { it.isNotBlank() }?.let { artist ->
                    add(SheetOption("Go to artist", Icons.Filled.Person) { songActions.onGoToArtist(artist) })
                }
                add(SheetOption("Show properties", Icons.Filled.Info) { songActions.onOnlineProperties(track) })
                if (canRemoveSongs) {
                    add(SheetOption("Remove from playlist", Icons.Filled.RemoveCircleOutline) {
                        onRemoveSelection(emptySet(), setOf(track.sourceId))
                    })
                }
                add(SheetOption("Select", Icons.Filled.CheckCircle) {
                    selectedOnlineTrackIds = selectedOnlineTrackIds + track.sourceId
                })
                add(SheetOption("Share", Icons.Filled.Share) { shareOnlineTrack(context, track) })
            },
            onDismiss = { onlineOptions = null },
        )
    }

    playlistPickerSong?.let { song ->
        PlaylistPickerSheet(
            items = availablePlaylists.map(Playlist::toPickerItem),
            onSelect = { item ->
                onAddSongToPlaylist(item.id.toLong(), song)
                playlistPickerSong = null
            },
            onDismiss = { playlistPickerSong = null },
        )
    }

    playlistPickerOnlineTrack?.let { track ->
        PlaylistPickerSheet(
            items = availablePlaylists.map(Playlist::toPickerItem),
            onSelect = { item ->
                onAddOnlineTrackToPlaylist(item.id.toLong(), track)
                playlistPickerOnlineTrack = null
            },
            onDismiss = { playlistPickerOnlineTrack = null },
        )
    }

    if (showSelectionPlaylistPicker) {
        PlaylistPickerSheet(
            items = availablePlaylists.map(Playlist::toPickerItem),
            onSelect = { item ->
                val targetPlaylistId = item.id.toLong()
                selectedSongs.forEach { song -> onAddSongToPlaylist(targetPlaylistId, song) }
                selectedOnlineTracks.forEach { track -> onAddOnlineTrackToPlaylist(targetPlaylistId, track) }
                showSelectionPlaylistPicker = false
                clearSelection()
            },
            onDismiss = { showSelectionPlaylistPicker = false },
        )
    }

    if (showRemoveSelectionConfirmation) {
        AlertDialog(
            onDismissRequest = { showRemoveSelectionConfirmation = false },
            title = { Text("Remove selected songs?") },
            text = {
                Text(
                    if (isOnlineOnly || (detail.crossSyncLink != null && !detail.crossSyncLink.followOnly)) {
                        "They leave this playlist here and on ${onlineService.label}. Downloaded songs stay in your library."
                    } else {
                        "They leave this playlist, but stay in your library."
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        selectedPending.forEach { onRemovePendingTrack(it.pending) }
                        onRemoveSelection(
                            selectedSongIds,
                            selectedOnlineTrackIds + selectedPending.map { it.pending.remoteTrack.sourceId },
                        )
                        showRemoveSelectionConfirmation = false
                        clearSelection()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveSelectionConfirmation = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }

    if (showRename && detail.playlist != null) {
        var newName by remember(detail.playlist.name) { mutableStateOf(detail.playlist.name) }
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("Rename playlist") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text("Name") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        onRenamePlaylist(newName)
                        showRename = false
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { showRename = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }

    if (showCoverPicker) {
        val coverChoices = (
            detail.tracks.mapNotNull { it.artworkUri } +
                detail.onlineTracks.mapNotNull { it.thumbnailUrl }
            ).distinct().take(12)
        AlertDialog(
            onDismissRequest = { showCoverPicker = false },
            title = { Text("Change cover") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (coverChoices.isNotEmpty()) {
                        Text("Pick a song cover", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(coverChoices, key = { it }) { uri ->
                                ArtworkImage(
                                    model = uri,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clickable {
                                            onSetCover(uri)
                                            showCoverPicker = false
                                        },
                                    shape = InamiArtworkShapes.thumbnail,
                                )
                            }
                        }
                    }
                    TextButton(onClick = { imagePicker.launch(arrayOf("image/*")) }, shapes = ButtonDefaults.shapes()) {
                        Text("Pick an image from this device")
                    }
                    if (detail.playlist?.customArtworkUri != null) {
                        TextButton(onClick = {
                            onSetCover(null)
                            showCoverPicker = false
                        },
                            shapes = ButtonDefaults.shapes(),) { Text("Remove custom cover") }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showCoverPicker = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }

    if (showShareOptions && detail.playlist != null) {
        PlaylistShareSheet(
            name = detail.playlist.name,
            artworkModel = playlistCoverModel(detail.playlist, detail.rows),
            link = shareLink,
            songs = if (detail.onlineLoading && detail.tracks.isEmpty() && detail.onlineTracks.isEmpty()) {
                PlaylistShareSongs.Loading
            } else {
                PlaylistShareSongs.Ready(detail.tracks, detail.onlineTracks)
            },
            onRetrySongs = { onRefresh?.invoke() },
            onDismiss = { showShareOptions = false },
        )
    }


    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text("Delete playlist?") },
            text = {
                Text(
                    if (isOnlineOnly && onOpenCrossSync != null) {
                        onlineService.deleteOnlineText(localStays = true)
                    } else if (detail.crossSyncLink?.let { it.fromYouTubeMusic && it.editsOnline } == true) {
                        onlineService.deleteEverywhereText()
                    } else if (isOnlineOnly) {
                        onlineService.deleteOnlineText(localStays = false)
                    } else {
                        "This removes the playlist, but keeps its songs in your library."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirmation = false
                    onDeletePlaylist()
                },
                    shapes = ButtonDefaults.shapes(),) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirmation = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
        )
    }

    if (showImportLog) {
        detail.playlist?.importLog?.let { log ->
            PlaylistImportReportDialog(
                playlistName = detail.playlist.name,
                log = log,
                onDismiss = { showImportLog = false },
                onResolveNotFound = if (onResolveNotFound != null && log.notFound.isNotEmpty()) {
                    {
                        onResolveNotFound()
                        showImportLog = false
                    }
                } else {
                    null
                },
            )
        }
    }

    if (showResolveLogs) {
        val newestLogs = remember(resolveLogs) { resolveLogs.keyedUniquely(::resolveLogStableKey).asReversed() }
        AlertDialog(
            onDismissRequest = { showResolveLogs = false },
            title = { Text("Resolve logs") },
            text = {
                LazyColumn {
                    items(newestLogs, key = { it.key }) { (_, entry) ->
                        Text(
                            text = entry.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (entry.isError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showResolveLogs = false }, shapes = ButtonDefaults.shapes()) { Text("Done") } },
        )
    }
}

@Composable
private fun PlaylistTrackList(
    playlist: Playlist,
    headerTopInset: Dp,
    onHeaderCollapse: ((Float) -> Unit)?,
    rows: List<PlaylistDisplayRow>,
    order: PlaylistOrderUi?,
    artworkModel: String?,
    tracks: List<Song>,
    showCovers: Boolean,
    onlineTracks: List<RemoteTrack>,
    pendingTracks: List<PendingPlaylistTrackItem> = emptyList(),
    offline: PlaylistOfflineUi? = null,
    offlineActions: PlaylistOfflineActions? = null,
    onlineError: String? = null,
    pendingPlayable: Boolean = false,
    recommendations: PlaylistRecommendationsUi = PlaylistRecommendationsUi(),
    onRecommendationPlay: (RemoteTrack) -> Unit = {},
    onRecommendationAdd: (RemoteTrack) -> Unit = {},
    onRecommendationsRefresh: () -> Unit = {},
    onDismissRecommendationMessage: () -> Unit = {},
    onlineLoading: Boolean,
    choice: (@Composable (enabled: Boolean) -> Unit)? = null,
    source: OnlineService? = null,
    movesRows: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(),
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onAddMusic: () -> Unit,
    onDelete: () -> Unit,
    onShowImportLog: () -> Unit,
    onMove: (Int, Int) -> Unit,
    onDrop: () -> Unit,
    onRemove: (Long) -> Unit,
    onSongClick: (Long) -> Unit,
    onOnlineTrackClick: (RemoteTrack) -> Unit,
    onSongOptions: (Song) -> Unit,
    onOnlineOptions: (RemoteTrack) -> Unit,
    onRetryPendingTrack: (PendingPlaylistTrackItem) -> Unit = {},
    onRemovePendingTrack: (com.tanos.inami.data.PendingPlaylistTrack) -> Unit = {},
    onPendingOptions: (PendingPlaylistTrackItem) -> Unit = {},
    selectedPendingIds: Set<String> = emptySet(),
    onTogglePendingSelection: (String) -> Unit = {},
    onChangeCover: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onOpenCrossSync: (() -> Unit)? = null,
    onlinePlaylistCanDelete: Boolean = false,
    playingSongId: Long?,
    isOnlineOnly: Boolean = false,
    onShowResolveLogs: () -> Unit = {},
    spotifyLink: SpotifyPlaylistLink? = null,
    spotifySyncProgress: Float? = null,
    onlinePlaylistInLibrary: Boolean? = null,
    onlinePlaylistLibraryUpdating: Boolean = false,
    onToggleOnlinePlaylistLibrary: () -> Unit = {},
    hasResolveLogs: Boolean = false,
    selectionActive: Boolean,
    selectedSongIds: Set<Long>,
    selectedOnlineTrackIds: Set<String>,
    onToggleSongSelection: (Long) -> Unit,
    onToggleOnlineTrackSelection: (String) -> Unit,
    unavailableSongIds: Set<Long> = emptySet(),
    recoveries: Map<Long, MissingSongRecoveryState> = emptyMap(),
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    // Dragging sets the playlist's own order, so it needs that order on screen.
    val inOwnOrder = order?.sort?.isPlaylistOrder != false
    val songsLead = remember(rows, tracks.size) { rows.songsLead(tracks.size) }
    val reorderState = rememberReorderState(
        onMove = onMove,
        onDrop = onDrop,
        leadingItems = 1,
        movableCount = if (movesRows) rows.size else tracks.size,
    )
    val fastScrollKeys = remember(rows) { rows.map { it.key } }
    val listPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 16.dp)
    var isFastScrollbarDragging by remember { mutableStateOf(false) }
    if (onHeaderCollapse != null) {
        val listState = reorderState.listState
        val report by rememberUpdatedState(onHeaderCollapse)
        LaunchedEffect(listState) {
            snapshotFlow { headerCollapseFraction(listState) }
                .distinctUntilChanged()
                .collect { report(it) }
        }
    }
    PlaylistRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh?.takeIf { reorderState.draggingIndex == null && !selectionActive },
        indicatorPadding = PaddingValues(top = headerTopInset),
        modifier = modifier,
    ) {
    InamiFastScrollbar(
        listState = reorderState.listState,
        items = fastScrollKeys,
        itemKey = { it },
        itemToLazyIndex = { it + 1 },
        // Playlists keep the user's own order, so title letters would jump around; label by position instead.
        labelForItem = { _, index, total -> "Song ${index + 1} of $total" },
        isEnabled = reorderState.draggingIndex == null,
        showPreviewLabel = false,
        onDraggingChanged = { isFastScrollbarDragging = it },
        contentPadding = listPadding,
        modifier = Modifier.fillMaxSize(),
    ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = reorderState.listState,
        contentPadding = listPadding,
    ) {
        item(key = "playlist_header") {
            PlaylistHeader(
                playlist = playlist,
                artworkModel = artworkModel,
                tracks = tracks,
                onlineTracks = onlineTracks,
                onlineTrackCount = onlineTracks.size + pendingTracks.size,
                selectionActive = selectionActive,
                fastScrollDragging = isFastScrollbarDragging,
                offline = offline,
                offlineActions = offlineActions,
                choice = choice,
                source = source,
                onPlay = onPlay,
                onShuffle = onShuffle,
                onAddMusic = onAddMusic,
                onDelete = onDelete,
                onShowImportLog = onShowImportLog,
                onChangeCover = onChangeCover,
                onRename = onRename,
                onShare = onShare,
                onOpenCrossSync = onOpenCrossSync,
                onlinePlaylistCanDelete = onlinePlaylistCanDelete,
                isOnlineOnly = isOnlineOnly,
                onShowResolveLogs = onShowResolveLogs,
                onlinePlaylistInLibrary = onlinePlaylistInLibrary,
                onlinePlaylistLibraryUpdating = onlinePlaylistLibraryUpdating,
                onToggleOnlinePlaylistLibrary = onToggleOnlinePlaylistLibrary,
                hasResolveLogs = hasResolveLogs,
                spotifyLink = spotifyLink,
                spotifySyncProgress = spotifySyncProgress,
                order = order,
            )
        }
        if (rows.isEmpty()) {
            if (onlineLoading) {
                items(8, key = { "online_skeleton_$it" }) { index ->
                    OnlineTrackSkeletonRow(index = index)
                }
            } else if (onlineError != null) {
                item(key = "playlist_error") { PlaylistLoadError(onlineError, onRefresh) }
            } else {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("This playlist is empty", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Add tracks from your library to start listening.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
            val selected = row.isSelected(selectedSongIds, selectedOnlineTrackIds, selectedPendingIds)
            val run = if (selectionActive) {
                selectionRun(
                    selected = selected,
                    previousSelected = rows.getOrNull(index - 1)
                        .isSelected(selectedSongIds, selectedOnlineTrackIds, selectedPendingIds),
                    nextSelected = rows.getOrNull(index + 1)
                        .isSelected(selectedSongIds, selectedOnlineTrackIds, selectedPendingIds),
                )
            } else {
                SelectionRun.NONE
            }
            val moveIndex = when {
                !inOwnOrder -> null
                movesRows -> index
                row is PlaylistDisplayRow.Local && songsLead -> row.localIndex
                else -> null
            }
            val dragging = moveIndex != null && reorderState.isDragging(moveIndex)
            val moving = if (moveIndex == null) {
                Modifier
            } else {
                Modifier
                    .offset { IntOffset(0, reorderState.offsetFor(moveIndex).roundToInt()) }
                    .zIndex(if (dragging) 1f else 0f)
            }
            val handle = if (moveIndex != null && !selectionActive) Modifier.reorderHandle(reorderState, moveIndex) else Modifier
            when (row) {
                is PlaylistDisplayRow.Local -> {
                    PlaylistTrackRow(
                        index = index,
                        song = row.song,
                        showCover = showCovers,
                        dragging = dragging,
                        unavailable = row.song.id in unavailableSongIds,
                        recovery = recoveries[row.song.id],
                        isCurrent = row.song.id == playingSongId,
                        selected = selected,
                        selectionRun = run,
                        onClick = {
                            if (selectionActive) onToggleSongSelection(row.song.id) else onSongClick(row.song.id)
                        },
                        onOptions = { onSongOptions(row.song) },
                        reorderModifier = handle,
                        modifier = moving.testTag("playlist_track_${row.localIndex}"),
                    )
                }
                is PlaylistDisplayRow.Pending -> {
                    val downloadId = row.item.pending.downloadId
                    val track = row.item.pending.remoteTrack
                    PendingTrackRow(
                        index = index,
                        item = row.item,
                        showCover = showCovers,
                        isCurrent = playingSongId == onlineTrackPlaybackSongId(track),
                        selected = selected,
                        selectionRun = run,
                        onClick = {
                            when {
                                selectionActive -> onTogglePendingSelection(downloadId)
                                pendingPlayable -> onOnlineTrackClick(track)
                                else -> onPendingOptions(row.item)
                            }
                        },
                        onOptions = { onPendingOptions(row.item) },
                        onRetry = { onRetryPendingTrack(row.item) },
                        reorderModifier = handle,
                        modifier = moving.testTag("pending_track_$downloadId"),
                    )
                }
                is PlaylistDisplayRow.Online -> OnlineTrackRow(
                    index = index,
                    track = row.track,
                    downloaded = row.localSong != null,
                    showCover = showCovers,
                    isCurrent = playingSongId == (row.localSong?.id ?: onlineTrackPlaybackSongId(row.track)),
                    selected = selected,
                    selectionRun = run,
                    onClick = {
                        if (selectionActive) onToggleOnlineTrackSelection(row.track.sourceId) else onOnlineTrackClick(row.track)
                    },
                    onOptions = { onOnlineOptions(row.track) },
                    reorderModifier = handle,
                    modifier = moving,
                )
            }
        }
        if (!selectionActive && recommendations.status != PlaylistRecommendationStatus.Hidden) {
            item(key = "playlist_recommendations") {
                PlaylistRecommendationSection(
                    state = recommendations,
                    onPlay = onRecommendationPlay,
                    onAdd = onRecommendationAdd,
                    onRefresh = onRecommendationsRefresh,
                    onDismissMessage = onDismissRecommendationMessage,
                )
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
    }
    }
}

@Composable
private fun PlaylistHeader(
    choice: (@Composable (enabled: Boolean) -> Unit)?,
    source: OnlineService?,
    playlist: Playlist,
    artworkModel: String?,
    tracks: List<Song>,
    onlineTracks: List<RemoteTrack>,
    onlineTrackCount: Int,
    selectionActive: Boolean,
    fastScrollDragging: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onAddMusic: () -> Unit,
    onDelete: () -> Unit,
    onShowImportLog: () -> Unit,
    onChangeCover: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onOpenCrossSync: (() -> Unit)? = null,
    offline: PlaylistOfflineUi? = null,
    offlineActions: PlaylistOfflineActions? = null,
    onlinePlaylistCanDelete: Boolean = false,
    isOnlineOnly: Boolean = false,
    onlinePlaylistInLibrary: Boolean? = null,
    onlinePlaylistLibraryUpdating: Boolean = false,
    onToggleOnlinePlaylistLibrary: () -> Unit = {},
    onShowResolveLogs: () -> Unit = {},
    hasResolveLogs: Boolean = false,
    spotifyLink: SpotifyPlaylistLink? = null,
    spotifySyncProgress: Float? = null,
    order: PlaylistOrderUi? = null,
    favouritesViewModel: FavouritesViewModel = hiltViewModel(),
) {
    val favoritePlaylistIds by favouritesViewModel.favoritePlaylistIds.collectAsStateWithLifecycle()
    val liked = playlist.id in favoritePlaylistIds
    var showActionsSheet by remember { mutableStateOf(false) }
    val totalTracks = tracks.size + onlineTrackCount
    val durationMs = remember(tracks, onlineTracks) {
        tracks.sumOf { it.durationMs.coerceAtLeast(0L) } + onlineTracks.sumOf { it.durationMs.coerceAtLeast(0L) }
    }
    val ui = PlaylistHeaderUi(
        title = playlist.name,
        artwork = artworkModel,
        trackCount = totalTracks,
        durationMs = durationMs,
        liked = liked,
        enabled = !selectionActive,
        fastScrollDragging = fastScrollDragging,
        onlineInLibrary = onlinePlaylistInLibrary,
        onlineLibraryUpdating = onlinePlaylistLibraryUpdating,
        owner = spotifyLink?.owner,
        sourceName = if (spotifyLink != null) OnlineService.SPOTIFY.label else source?.label,
        sourceSongCount = spotifyLink?.totalSongs,
        sourceProgress = spotifySyncProgress,
    )
    val actions = remember(playlist.id, onPlay, onShuffle, onAddMusic, onToggleOnlinePlaylistLibrary) {
        PlaylistHeaderActions(
            onPlay = onPlay,
            onShuffle = onShuffle,
            onToggleLike = { favouritesViewModel.togglePlaylist(playlist.id) },
            onAddMusic = onAddMusic,
            onMore = { showActionsSheet = true },
            onToggleOnlineLibrary = onToggleOnlinePlaylistLibrary,
        )
    }
    Column {
        StyledPlaylistHeader(ui, actions)
        choice?.invoke(!selectionActive)
        if (offline != null && offlineActions != null) {
            PlaylistOfflineBar(
                ui = offline,
                actions = offlineActions,
                enabled = !selectionActive,
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp),
            )
        }
        if (order != null && totalTracks > 1) {
            PlaylistSortRow(
                sort = order.sort,
                onSort = order.onSort,
                enabled = !selectionActive,
                modifier = Modifier
                    .fadeWhileFastScrolling(fastScrollDragging)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 12.dp),
            )
        }
    }
    if (showActionsSheet) {
        val download = offline?.menuChoice?.takeIf { offlineActions != null && offline.total > 0 }
        val onDownloadChoice: (PlaylistDownloadChoice) -> Unit = { offlineActions?.onKeepOffline?.invoke(it.startsDownloads) }
        if (isOnlineOnly) {
            OnlinePlaylistActionsSheet(
                title = playlist.name,
                songCount = totalTracks,
                artworkModel = ui.artwork,
                download = download,
                crossSyncEnabled = onOpenCrossSync != null,
                deleteAvailable = onlinePlaylistCanDelete,
                onPlay = onPlay,
                onDownload = onDownloadChoice,
                onCrossSync = { onOpenCrossSync?.invoke() },
                onShare = onShare,
                onDelete = onDelete,
                onDismiss = { showActionsSheet = false },
            )
        } else {
            PlaylistActionsSheet(
                // Same cover as the header, including matched online rows the stored playlist leaves out.
                playlist = playlist.copy(trackCount = totalTracks, customArtworkUri = ui.artwork),
                download = download,
                onDownload = onDownloadChoice,
                crossSyncEnabled = onOpenCrossSync != null,
                onPlay = onPlay,
                onRename = onRename,
                onChangeCover = onChangeCover,
                onCrossSync = { onOpenCrossSync?.invoke() },
                onShare = onShare,
                onDelete = onDelete,
                onDismiss = { showActionsSheet = false },
            )
        }
    }
}

@Composable
internal fun PlaylistTrackRow(
    index: Int,
    song: Song,
    showCover: Boolean,
    dragging: Boolean,
    isCurrent: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onOptions: () -> Unit,
    reorderModifier: Modifier,
    modifier: Modifier = Modifier,
    unavailable: Boolean = false,
    recovery: MissingSongRecoveryState? = null,
    selectionRun: SelectionRun = SelectionRun.NONE,
) {
    val corners = animateSelectionRunCorners(
        run = if (selected && selectionRun == SelectionRun.NONE) SelectionRun.SINGLE else selectionRun,
        restingCorner = PlaylistRowCorner,
    )
    val contentAlpha by animateFloatAsState(
        targetValue = when {
            !unavailable -> 1f
            recovery.isRecovering -> 0.6f
            else -> 0.38f
        },
        animationSpec = InamiMotion.current.effects(),
        label = "playlist song availability",
    )
    val highlightColor by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            isCurrent -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else -> Color.Transparent
        },
        animationSpec = InamiMotion.current.effects(),
        label = "current playlist song highlight",
    )
    val titleColor by animateColorAsState(
        targetValue = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        animationSpec = InamiMotion.current.effects(),
        label = "current playlist song title",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.dp)
            .graphicsLayer {
                shape = corners.shape()
                clip = true
            }
            .background(highlightColor)
            .semantics {
                this.selected = selected
                when {
                    unavailable -> stateDescription = missingSongStatusText(recovery)
                    isCurrent -> stateDescription = "Currently playing"
                }
            }
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onOptions,
            )
            .padding(start = 8.dp, end = 6.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylistRowLeading(
            index = index,
            artwork = song.artworkUri,
            showCover = showCover,
            isCurrent = isCurrent,
            modifier = Modifier.graphicsLayer { alpha = contentAlpha },
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = playlistTrackFontWeight(isCurrent),
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = contentAlpha },
            )
            val plays = LocalAutoPlaylistPlays.current[com.tanos.inami.data.AutoPlaylistStatus.playCountKey(song.id)]
            Text(
                text = buildString {
                    appendPlays(plays)
                    append(song.artist)
                    if (song.durationMs > 0L) append(" · ${formatDuration(song.durationMs)}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = contentAlpha },
            )
            AnimatedVisibility(visible = unavailable) {
                MissingSongStatusLine(recovery)
            }
        }
        AnimatedVisibility(visible = unavailable) {
            MissingSongIndicator(recovery)
        }
        InamiTooltip("Track options") {
            IconButton(onClick = onOptions, modifier = reorderModifier, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Track options")
            }
        }
    }
}

private fun Playlist.toPickerItem() = PlaylistPickerItem(
    id = id.toString(),
    title = name,
    supportingText = "$trackCount songs",
    artworkUri = coverModel,
)

private data class SheetOption(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val action: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SongOptionsSheet(
    title: String,
    subtitle: String?,
    tertiary: String?,
    artworkModel: Any?,
    options: List<SheetOption>,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(
                    model = artworkModel,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    shape = InamiArtworkShapes.thumbnail,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    subtitle?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    tertiary?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
            options.forEach { option ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            option.action()
                            onDismiss()
                        }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        option.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(option.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

private fun sharePlaylistSelection(
    context: android.content.Context,
    songs: List<Song>,
    onlineTracks: List<RemoteTrack>,
) {
    if (songs.isEmpty() && onlineTracks.isEmpty()) return
    runCatching {
        val intent = if (onlineTracks.isEmpty()) {
            android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE).apply {
                type = "audio/*"
                putParcelableArrayListExtra(
                    android.content.Intent.EXTRA_STREAM,
                    ArrayList(songs.map { android.net.Uri.parse(it.sourceUri) }),
                )
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(
                    android.content.Intent.EXTRA_TEXT,
                    buildString {
                        songs.forEach { appendLine("${it.artist} - ${it.title}") }
                        onlineTracks.forEach { appendLine("${it.title}: ${it.sourceUrl}") }
                    }.trim(),
                )
            }
        }
        context.startActivity(android.content.Intent.createChooser(intent, "Share songs"))
    }
}

private fun shareSongFile(context: android.content.Context, song: Song) {
    runCatching {
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri.parse(song.sourceUri))
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(android.content.Intent.createChooser(intent, song.title))
    }
}

private fun shareOnlineTrack(context: android.content.Context, track: RemoteTrack) {
    runCatching {
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, "${track.title} — ${track.sourceUrl}")
        }
        context.startActivity(android.content.Intent.createChooser(intent, track.title))
    }
}

@Composable
private fun OnlineTrackSkeletonRow(
    index: Int,
    modifier: Modifier = Modifier,
) {
    val alpha = if (InamiMotion.current.decorative) {
        val pulse by rememberInfiniteTransition(label = "online skeleton").animateFloat(
            initialValue = 0.25f,
            targetValue = 0.6f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 640, delayMillis = index * 60),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "skeleton alpha",
        )
        pulse
    } else {
        0.4f
    }
    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(14.dp)
                    .background(color, MaterialTheme.shapes.extraSmall),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier
                    .fillMaxWidth(0.55f)
                    .height(14.dp)
                    .background(color, MaterialTheme.shapes.small),
            )
            Box(
                Modifier
                    .fillMaxWidth(0.35f)
                    .height(11.dp)
                    .background(color.copy(alpha = alpha * 0.7f), MaterialTheme.shapes.small),
            )
        }
        Box(Modifier.padding(12.dp).size(20.dp).background(color, MaterialTheme.shapes.medium))
    }
}

@Composable
private fun OnlineTrackRow(
    index: Int,
    track: RemoteTrack,
    downloaded: Boolean,
    showCover: Boolean,
    isCurrent: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
    selectionRun: SelectionRun = SelectionRun.NONE,
    reorderModifier: Modifier = Modifier,
) {
    val corners = animateSelectionRunCorners(
        run = if (selected && selectionRun == SelectionRun.NONE) SelectionRun.SINGLE else selectionRun,
        restingCorner = PlaylistRowCorner,
    )
    val highlightColor by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            isCurrent -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else -> Color.Transparent
        },
        animationSpec = InamiMotion.current.effects(),
        label = "current online song highlight",
    )
    val titleColor by animateColorAsState(
        targetValue = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        animationSpec = InamiMotion.current.effects(),
        label = "current online song title",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.dp)
            .graphicsLayer {
                shape = corners.shape()
                clip = true
            }
            .background(highlightColor)
            .semantics {
                this.selected = selected
                when {
                    isCurrent -> stateDescription = "Currently playing"
                    downloaded -> stateDescription = "On this phone"
                }
            }
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onOptions,
            )
            .padding(start = 8.dp, end = 6.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylistRowLeading(
            index = index,
            artwork = track.thumbnailUrl,
            showCover = showCover,
            isCurrent = isCurrent,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                color = titleColor,
                fontWeight = playlistTrackFontWeight(isCurrent),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val plays = LocalAutoPlaylistPlays.current[com.tanos.inami.data.AutoPlaylistStatus.onlinePlayCountKey(track.sourceId)]
            Text(
                text = buildString {
                    appendPlays(plays)
                    append(track.artist ?: track.service.label)
                    if (track.durationMs > 0L) append(" · ${formatDuration(track.durationMs)}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        AnimatedVisibility(visible = downloaded) {
            Icon(
                Icons.Rounded.DownloadDone,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 8.dp).size(20.dp),
            )
        }
        InamiTooltip("Track options") {
            IconButton(onClick = onOptions, modifier = reorderModifier, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Track options")
            }
        }
    }
}


private fun PlaylistDisplayRow?.isSelected(songIds: Set<Long>, trackIds: Set<String>, pendingIds: Set<String>): Boolean =
    when (this) {
        is PlaylistDisplayRow.Local -> song.id in songIds
        is PlaylistDisplayRow.Online -> track.sourceId in trackIds
        is PlaylistDisplayRow.Pending -> item.pending.downloadId in pendingIds
        null -> false
    }

@Composable
private fun PlaylistLoadError(message: String, onRetry: (() -> Unit)?) {
    val haptic = LocalHapticController.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Couldn't load this playlist", style = MaterialTheme.typography.titleMediumEmphasized)
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (onRetry != null) {
            FilledTonalButton(
                onClick = {
                    haptic.quickClick()
                    onRetry()
                },
                shapes = ButtonDefaults.shapes(),
            ) { Text("Try again") }
        }
    }
}

internal val PlaylistRowCorner = 16.dp

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1_000
    return "${totalSeconds / 60}:${(totalSeconds % 60).toString().padStart(2, '0')}"
}

@Preview(showBackground = true, widthDp = 432, heightDp = 900)
@Composable
private fun PlaylistBuilderContentPreview() {
    val sampleSongs = listOf(
        Song(1, "Nightcall", "Kavinsky", "OutRun", 257_000, sourceUri = ""),
        Song(2, "Resonance", "Home", "Odyssey", 212_000, sourceUri = ""),
    )
    InamiTheme {
        PlaylistBuilderContent(
            detail = PlaylistDetailState(
                loaded = true,
                playlist = Playlist(1, "Synthwave Mix", 0),
                tracks = sampleSongs,
                rows = sampleSongs.mapIndexed { index, song -> PlaylistDisplayRow.Local(index, song) },
            ),
            availablePlaylists = emptyList(),
            onAddSongToPlaylist = { _, _ -> },
            onAddOnlineTrackToPlaylist = { _, _ -> },
            onAddMusic = {},
            onPlaySelection = { _, _ -> },
            onRemoveSelection = { _, _ -> },
            onRenamePlaylist = {},
            onSetCover = {},
            songActions = SongSheetActions(
                onPlaySongNext = {},
                onPlayOnlineNext = {},
                onRecycleSong = {},
                onDownload = {},
                onGoToArtist = {},
                onGoToAlbum = {},
                onSongProperties = {},
                onOnlineProperties = {},
            ),
            onNavigateUp = {},
            onSongClick = {},
            onMoveTrack = { _, _ -> },
            onCommitReorder = {},
            onRemoveFromPlaylist = {},
            onDeletePlaylist = {},
            onOnlineTrackClick = {},
            showCovers = false,
            playingSongId = 1,
        )
    }
}

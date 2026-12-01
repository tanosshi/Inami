package com.tanos.inami.feature.library.playlist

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
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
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
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.feature.library.browse.EmptyState
import com.tanos.inami.feature.library.browse.FavouritesViewModel
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.LoadingState
import com.tanos.inami.feature.library.browse.InamiFastScrollbar
import com.tanos.inami.feature.library.browse.unicodeBucket
import com.tanos.inami.feature.library.browse.SelectionRun
import com.tanos.inami.feature.library.browse.animateSelectionRunCorners
import com.tanos.inami.feature.library.browse.selectionRun
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongListItem
import com.tanos.inami.data.ResolveLogEntry
import com.tanos.inami.data.MissingSongRecoveryState
import com.tanos.inami.model.RemoteTrack
import kotlinx.coroutines.flow.flowOf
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
import kotlin.math.roundToInt

// Sections (top-level declarations, file order — search the name):
//   PlaylistBuilderScreen()
//   LocalAutoPlaylistPlays
//   appendPlays()
//   currentOnlinePlaylistState()
//   OnlinePlaylistScreen()
//   shouldShowPlaylistCrossSync()
//   SongSheetActions
//   PlaylistBuilderContent()
//   PlaylistDisplayRow
//   mergePlaylistDisplayRows()
//   PlaylistFastScrollEntry
//   PlaylistTrackList()
//   PlaylistHeader()
//   PlaylistTrackRow()
//   toPickerItem()
//   SheetOption
//   SongOptionsSheet()
//   buildM3u()
//   sharePlaylistSelection()
//   shareSongFile()
//   shareOnlineTrack()
//   OnlineTrackSkeletonRow()
//   OnlineTrackRow()
//   isSelectedRow()
//   PlaylistRowCorner
//   formatDuration()
//   PlaylistBuilderContentPreview()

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
    viewModel: PlaylistViewModel = hiltViewModel(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
) {
    LaunchedEffect(playlistId) { viewModel.observeDetail(playlistId) }
    val collectedDetail by viewModel.detail.collectAsStateWithLifecycle()
    val detail = if (collectedDetail.playlistId == playlistId) {
        collectedDetail
    } else {
        PlaylistDetailState(playlistId = playlistId)
    }
    val libraryTracks = libraryViewModel.pagedTracks.collectAsLazyPagingItems()
    val playlistsState by viewModel.playlists.collectAsStateWithLifecycle()
    val availablePlaylists = when (val state = playlistsState) {
        is UiState.Content -> state.data.filterNot { it.id == playlistId }
        else -> emptyList()
    }
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val appSettings by viewModel.settings.collectAsStateWithLifecycle()
    val recommendations by viewModel.recommendations.collectAsStateWithLifecycle()
    val resolveLogs by viewModel.resolveLogs.collectAsStateWithLifecycle()
    val resolveEnginesAvailable = appSettings.streamingEnabled || appSettings.soulseekSearchEnabled
    val playCounts by remember(playlistId) { viewModel.autoPlaylistPlayCounts(playlistId) }
        .collectAsStateWithLifecycle(emptyMap())
    val screenStyle = appSettings.libraryDisplay.playlistScreenStyle

    CompositionLocalProvider(
        LocalAutoPlaylistPlays provides playCounts,
        LocalPlaylistScreenStyle provides screenStyle,
    ) {
    PlaylistBuilderContent(
        detail = detail,
        contentPadding = contentPadding,
        showCovers = appSettings.playlistShowCovers,
        libraryTracks = libraryTracks,
        availablePlaylists = availablePlaylists,
        onAddSongToPlaylist = { targetPlaylistId, song ->
            viewModel.addToPlaylist(targetPlaylistId, listOf(song.id))
        },
        onAddOnlineTrackToPlaylist = viewModel::addOnlineTrackToPlaylist,
        onPlaySelection = viewModel::playSelection,
        onRemoveSelection = { localSongIds, onlineTrackIds ->
            viewModel.removeSelection(playlistId, localSongIds, onlineTrackIds)
        },
        onNavigateUp = onNavigateUp,
        // Songs opened from a playlist queue ONLY that playlist's tracks.
        onSongClick = { songId ->
            val playable = detail.tracks.filterNot { it.id in detail.unavailableSongIds }
            onPlaySongInPlaylist?.invoke(playable, songId) ?: onSongClick(songId)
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
        onAddToPlaylist = { viewModel.addToPlaylist(playlistId, it) },
        onOpenCrossSync = if (shouldShowPlaylistCrossSync(detail.crossSyncLink)) {
            { onOpenCrossSync(playlistId) }
        } else {
            null
        },
        onDeletePlaylist = {
            viewModel.deletePlaylist(playlistId)
            onNavigateUp()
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
            onDownload = viewModel::downloadOnlineTrack,
            onGoToArtist = { song -> viewModel.openArtistFor(song, onOpenArtist) },
            onGoToAlbum = { song -> viewModel.openAlbumFor(song, onOpenAlbum) },
            onGoToOnlineArtist = onOpenOnlineArtist,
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
        modifier = modifier,
    )
    }
}

/** All-time plays per row of On repeat lately, keyed like [com.tanos.inami.data.AutoPlaylistStatus.playCounts]. */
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
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenOnlineArtist: (String) -> Unit = {},
    onOpenOnlineSongProperties: (RemoteTrack) -> Unit = {},
    onOpenCrossSync: (Long) -> Unit = {},
    viewModel: PlaylistViewModel = hiltViewModel(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
) {
    LaunchedEffect(playlistId) {
        viewModel.openYouTubeMusicPlaylistById(playlistId, title, thumbnailUrl, null)
    }
    val libraryTracks = libraryViewModel.pagedTracks.collectAsLazyPagingItems()
    val playlistsState by viewModel.playlists.collectAsStateWithLifecycle()
    val availablePlaylists = when (val state = playlistsState) {
        is UiState.Content -> state.data
        else -> emptyList()
    }
    val collectedYtm by viewModel.youtubeMusicDetail.collectAsStateWithLifecycle()
    val ytm = currentOnlinePlaylistState(playlistId, collectedYtm)
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val appSettings by viewModel.settings.collectAsStateWithLifecycle()
    val crossSyncLinks by viewModel.crossSyncLinks.collectAsStateWithLifecycle()
    val crossSyncLink = crossSyncLinks.firstOrNull {
        it.remotePlaylistId.removePrefix("VL") == playlistId.removePrefix("VL")
    }
    val detail = remember(ytm, playlistId, title, thumbnailUrl) {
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
            onlineTracks = ytm.tracks,
            onlineLoading = ytm.loading,
        )
    }

    val screenStyle = appSettings.libraryDisplay.playlistScreenStyle

    CompositionLocalProvider(LocalPlaylistScreenStyle provides screenStyle) {
    PlaylistBuilderContent(
        contentPadding = contentPadding,
        detail = detail,
        showCovers = appSettings.playlistShowCovers,
        libraryTracks = libraryTracks,
        availablePlaylists = availablePlaylists,
        onAddSongToPlaylist = { targetPlaylistId, song ->
            viewModel.addToPlaylist(targetPlaylistId, listOf(song.id))
        },
        onAddOnlineTrackToPlaylist = viewModel::addOnlineTrackToPlaylist,
        onPlaySelection = viewModel::playSelection,
        onRemoveSelection = { _, onlineTrackIds ->
            viewModel.removeOnlinePlaylistSelection(playlistId, onlineTrackIds)
        },
        onNavigateUp = onNavigateUp,
        onSongClick = {},
        onMoveTrack = { _, _ -> },
        onCommitReorder = {},
        onRemoveFromPlaylist = {},
        onAddToPlaylist = { songIds -> viewModel.addLocalSongsToOnlinePlaylist(playlistId, songIds) },
        onDeletePlaylist = {
            ytm.playlist?.let { playlist ->
                viewModel.deleteYouTubeMusicPlaylist(playlist, onNavigateUp)
            }
        },
        onOpenCrossSync = crossSyncLink
            ?.takeIf(::shouldShowPlaylistCrossSync)
            ?.let { link -> { onOpenCrossSync(link.localPlaylistId) } },
        onOnlineTrackClick = viewModel::playYouTubeMusicTrack,
        onRenamePlaylist = {},
        onSetCover = {},
        songActions = SongSheetActions(
            onPlaySongNext = {},
            onPlayOnlineNext = viewModel::playOnlineTrackNext,
            onRecycleSong = {},
            onDownload = viewModel::downloadOnlineTrack,
            onGoToArtist = {},
            onGoToAlbum = {},
            onGoToOnlineArtist = onOpenOnlineArtist,
            onSongProperties = {},
            onOnlineProperties = onOpenOnlineSongProperties,
        ),
        playingSongId = playbackState.currentSong?.id,
        isRefreshing = ytm.refreshing,
        onRefresh = viewModel::refreshYouTubeMusicPlaylist,
        isOnlineOnly = true,
        onPlayAllOverride = viewModel::playYouTubeMusicAll,
        onShuffleAllOverride = viewModel::playYouTubeMusicShuffled,
        onDownloadPlaylist = { ytm.playlist?.let(viewModel::downloadYouTubeMusicPlaylist) },
        onlinePlaylistCanDelete = ytm.isAccountLibraryPlaylist,
        onlinePlaylistInLibrary = ytm.isInLibrary.takeUnless { ytm.isAccountLibraryPlaylist },
        onlinePlaylistLibraryUpdating = ytm.libraryUpdating,
        onToggleOnlinePlaylistLibrary = viewModel::toggleYouTubeMusicPlaylistLibrary,
        modifier = modifier,
    )
    }
}

internal fun shouldShowPlaylistCrossSync(link: com.tanos.inami.data.CrossSyncPlaylistLink?): Boolean =
    link != null && !link.autoLinked

internal data class SongSheetActions(
    val onPlaySongNext: (Song) -> Unit,
    val onPlayOnlineNext: (RemoteTrack) -> Unit,
    val onRecycleSong: (Long) -> Unit,
    val onDownload: (RemoteTrack, DownloadFormat) -> Unit,
    val onGoToArtist: (Song) -> Unit,
    val onGoToAlbum: (Song) -> Unit,
    val onGoToOnlineArtist: (String) -> Unit,
    val onSongProperties: (Long) -> Unit,
    val onOnlineProperties: (RemoteTrack) -> Unit,
)

@Composable
private fun PlaylistBuilderContent(
    detail: PlaylistDetailState,
    contentPadding: PaddingValues = PaddingValues(),
    showCovers: Boolean,
    songActions: SongSheetActions,
    onRenamePlaylist: (String) -> Unit,
    onSetCover: (String?) -> Unit,
    libraryTracks: LazyPagingItems<SongListItem>,
    availablePlaylists: List<Playlist>,
    onAddSongToPlaylist: (Long, Song) -> Unit,
    onAddOnlineTrackToPlaylist: (Long, RemoteTrack) -> Unit,
    onPlaySelection: (List<Song>, List<RemoteTrack>) -> Unit,
    onRemoveSelection: (Set<Long>, Set<String>) -> Unit,
    onNavigateUp: () -> Unit,
    onSongClick: (Long) -> Unit,
    onMoveTrack: (Int, Int) -> Unit,
    onCommitReorder: () -> Unit,
    onRemoveFromPlaylist: (Long) -> Unit,
    onAddToPlaylist: (List<Long>) -> Unit,
    onDeletePlaylist: () -> Unit,
    onOpenCrossSync: (() -> Unit)? = null,
    onOnlineTrackClick: (RemoteTrack) -> Unit,
    onRetryPendingTrack: (com.tanos.inami.data.PendingPlaylistTrack, com.tanos.inami.data.CrossSyncRetry) -> Unit = { _, _ -> },
    onRemovePendingTrack: (com.tanos.inami.data.PendingPlaylistTrack) -> Unit = {},
    playingSongId: Long? = null,
    isOnlineOnly: Boolean = false,
    onPlayAllOverride: (() -> Unit)? = null,
    onShuffleAllOverride: (() -> Unit)? = null,
    onShufflePlaylistTracks: ((tracks: List<Song>) -> Unit)? = null,
    onDownloadPlaylist: (() -> Unit)? = null,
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
    modifier: Modifier = Modifier,
) {
    var showAddMusic by remember { mutableStateOf(false) }
    var missingSongOptions by remember { mutableStateOf<Song?>(null) }
    val playableTracks = remember(detail.tracks, detail.unavailableSongIds) {
        if (detail.unavailableSongIds.isEmpty()) detail.tracks
        else detail.tracks.filterNot { it.id in detail.unavailableSongIds }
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
    var downloadTrack by remember { mutableStateOf<RemoteTrack?>(null) }
    var showRename by remember { mutableStateOf(false) }
    var showCoverPicker by remember { mutableStateOf(false) }
    var showShareOptions by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val selectedSongs = detail.tracks.filter { it.id in selectedSongIds }
    val selectedOnlineTracks = detail.onlineTracks.filter { it.sourceId in selectedOnlineTrackIds }
    val selectedPending = detail.pendingTracks.filter { it.pending.downloadId in selectedPendingIds }
    val selectionCount = selectedSongIds.size + selectedOnlineTrackIds.size + selectedPendingIds.size
    val selectionActive = selectionCount > 0
    val allSelectableCount = detail.tracks.size + detail.onlineTracks.size + detail.pendingTracks.size
    val allSelected = allSelectableCount > 0 && selectionCount == allSelectableCount

    val motion = InamiMotion.current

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
    var frozenRows by remember { mutableStateOf<Pair<List<Song>, List<RemoteTrack>>?>(null) }
    LaunchedEffect(selectionActive) {
        frozenRows = if (selectionActive) detail.tracks to detail.onlineTracks else null
    }
    val shownTracks = frozenRows?.first ?: detail.tracks
    val shownOnlineTracks = frozenRows?.second ?: detail.onlineTracks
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
    val m3uExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/x-mpegurl"),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(buildM3u(detail.tracks, detail.onlineTracks).toByteArray())
                }
            }
        }
        showShareOptions = false
    }

    val screenStyle = LocalPlaylistScreenStyle.current
    val immersive = screenStyle.immersive
    val headerCollapse = remember { mutableFloatStateOf(0f) }
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val layoutDirection = LocalLayoutDirection.current
    val barFill = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(
        modifier = modifier,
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
                tracks = shownTracks,
                showCovers = showCovers,
                onlineTracks = shownOnlineTracks,
                pendingTracks = detail.pendingTracks,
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
                onAddMusic = { showAddMusic = true },
                onDelete = { showDeleteConfirmation = true },
                onShowImportLog = { showImportLog = true },
                onShowResolveLogs = { showResolveLogs = true },
                hasResolveLogs = resolveLogs.isNotEmpty(),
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
                onDownloadPlaylist = onDownloadPlaylist,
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
                // Only actions that apply to every selected row: downloads that never finished can only be
                // retried or removed, and a mix with real songs leaves just Remove.
                actions = buildList {
                    val onlyPending = selectedPending.size == selectionCount
                    if (selectedPending.isEmpty()) {
                        add(
                            SelectionAction("Play", Icons.Filled.PlayArrow) {
                                onPlaySelection(
                                    selectedSongs.filterNot { it.id in detail.unavailableSongIds },
                                    selectedOnlineTracks,
                                )
                                clearSelection()
                            },
                        )
                        add(
                            SelectionAction("Add to playlist", Icons.AutoMirrored.Filled.PlaylistAdd) {
                                showSelectionPlaylistPicker = true
                            },
                        )
                        add(
                            SelectionAction("Share", Icons.Filled.Share) {
                                sharePlaylistSelection(context, selectedSongs, selectedOnlineTracks)
                                clearSelection()
                            },
                        )
                    } else if (onlyPending && selectedPending.all { it.isStopped }) {
                        add(SelectionAction("Retry", Icons.Filled.Refresh) { retryItems = selectedPending })
                    }
                    add(
                        SelectionAction("Remove", Icons.Filled.RemoveCircleOutline) {
                            showRemoveSelectionConfirmation = true
                        },
                    )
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
                SheetOption("Go to artist", Icons.Filled.Person) { songActions.onGoToArtist(song) },
                SheetOption("Go to album", Icons.Filled.Album) { songActions.onGoToAlbum(song) },
                SheetOption("Remove from playlist", Icons.Filled.RemoveCircleOutline) { onRemoveFromPlaylist(song.id) },
                // The phone's properties screen reads its own files and stats.
                SheetOption("Show properties", Icons.Filled.Info) { songActions.onSongProperties(song.id) }.takeIf { backendPolicy.localFiles },
                SheetOption("Select", Icons.Filled.CheckCircle) { selectedSongIds = selectedSongIds + song.id },
                SheetOption("Delete", Icons.Filled.DeleteOutline) { songActions.onRecycleSong(song.id) }
                    .takeIf { backendPolicy.recycleSongs },
                // Another device's songs have no file on this phone to share.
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
                    add(SheetOption("Go to artist", Icons.Filled.Person) { songActions.onGoToArtist(song) })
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
            subtitle = track.artist ?: "YouTube Music",
            tertiary = if (item.isStopped) item.failureReason else null,
            artworkModel = track.thumbnailUrl,
            options = buildList {
                if (item.isStopped) add(SheetOption("Retry", Icons.Filled.Refresh) { retryItems = listOf(item) })
                track.artist?.takeIf { it.isNotBlank() }?.let { artist ->
                    add(SheetOption("Go to artist", Icons.Filled.Person) { songActions.onGoToOnlineArtist(artist) })
                }
                add(SheetOption("Select", Icons.Filled.CheckCircle) {
                    selectedPendingIds = selectedPendingIds + item.pending.downloadId
                })
                add(SheetOption("Remove", Icons.Filled.RemoveCircleOutline) { onRemovePendingTrack(item.pending) })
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
            subtitle = track.artist ?: "YouTube Music",
            tertiary = null,
            artworkModel = track.thumbnailUrl,
            options = buildList {
                add(SheetOption("Play", Icons.Filled.PlayArrow) { onOnlineTrackClick(track) })
                add(SheetOption("Download", Icons.Filled.Download) { downloadTrack = track })
                add(SheetOption("Play next", Icons.AutoMirrored.Filled.QueueMusic) { songActions.onPlayOnlineNext(track) })
                add(SheetOption("Add to playlist", Icons.AutoMirrored.Filled.PlaylistAdd) { playlistPickerOnlineTrack = track })
                track.artist?.takeIf { it.isNotBlank() }?.let { artist ->
                    add(SheetOption("Go to artist", Icons.Filled.Person) { songActions.onGoToOnlineArtist(artist) })
                }
                add(SheetOption("Show properties", Icons.Filled.Info) { songActions.onOnlineProperties(track) })
                // Rows synced from YouTube Music belong to the remote playlist; only this playlist's own online rows can go.
                if (isOnlineOnly || detail.crossSyncLink == null) {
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
                Text("This removes the selected songs from this playlist, but does not delete them from your library.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (selectedSongIds.isNotEmpty() || selectedOnlineTrackIds.isNotEmpty()) {
                            onRemoveSelection(selectedSongIds, selectedOnlineTrackIds)
                        }
                        selectedPending.forEach { onRemovePendingTrack(it.pending) }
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

    downloadTrack?.let { track ->
        AlertDialog(
            onDismissRequest = { downloadTrack = null },
            title = { Text("Download \"${track.title}\"") },
            text = { Text("Pick the format for this download.") },
            confirmButton = {
                TextButton(onClick = {
                    songActions.onDownload(track, DownloadFormat.FLAC)
                    downloadTrack = null
                },
                    shapes = ButtonDefaults.shapes(),) { Text("FLAC") }
            },
            dismissButton = {
                TextButton(onClick = {
                    songActions.onDownload(track, DownloadFormat.MP3)
                    downloadTrack = null
                },
                    shapes = ButtonDefaults.shapes(),) { Text("MP3") }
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
        AlertDialog(
            onDismissRequest = { showShareOptions = false },
            title = { Text("Share playlist") },
            text = { Text("Export the playlist as an M3U file or copy every song name to the clipboard.") },
            confirmButton = {
                TextButton(onClick = {
                    m3uExporter.launch("${detail.playlist.name}.m3u")
                },
                    shapes = ButtonDefaults.shapes(),) { Text("Export M3U") }
            },
            dismissButton = {
                TextButton(onClick = {
                    val names = (
                        detail.tracks.map { "${it.artist} - ${it.title}" } +
                            detail.onlineTracks.map { "${it.artist ?: "YouTube Music"} - ${it.title}" }
                        ).joinToString("\n")
                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                        as android.content.ClipboardManager
                    clipboard.setPrimaryClip(
                        android.content.ClipData.newPlainText(detail.playlist.name, names),
                    )
                    showShareOptions = false
                },
                    shapes = ButtonDefaults.shapes(),) { Text("Copy song names") }
            },
        )
    }

    if (showAddMusic) {
        val existingIds = detail.tracks.mapTo(mutableSetOf()) { it.id }
        AlertDialog(
            onDismissRequest = { showAddMusic = false },
            title = { Text("Add music") },
            text = {
                LazyColumn {
                    items(
                        count = libraryTracks.itemCount,
                        key = libraryTracks.itemKey(SongListItem::id),
                        contentType = libraryTracks.itemContentType { "library-song" },
                    ) { index ->
                        val song = libraryTracks[index]
                        if (song == null || song.id in existingIds) return@items
                        ListItem(
                            headlineContent = { Text(song.title, maxLines = 1) },
                            supportingContent = { Text(song.artist, maxLines = 1) },
                            leadingContent = {
                                ArtworkImage(
                                    model = song.artworkUri,
                                    contentDescription = null,
                                    modifier = Modifier.size(48.dp),
                                    shape = InamiArtworkShapes.thumbnail,
                                )
                            },
                            modifier = Modifier.clickable { onAddToPlaylist(listOf(song.id)) },
                        )
                    }
                    if (libraryTracks.itemCount == 0) {
                        item(key = "empty-library", contentType = "empty") {
                            Text("All library tracks are already in this playlist.")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddMusic = false }, shapes = ButtonDefaults.shapes()) { Text("Done") }
            },
        )
    }

    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text("Delete playlist?") },
            text = {
                Text(
                    if (isOnlineOnly && onOpenCrossSync != null) {
                        "Cross-sync will be detached first, then the YouTube Music playlist will be permanently deleted. Downloaded songs stay in your library."
                    } else if (isOnlineOnly) {
                        "This YouTube Music playlist will be permanently deleted. Downloaded songs stay in your library."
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
        AlertDialog(
            onDismissRequest = { showResolveLogs = false },
            title = { Text("Resolve logs") },
            text = {
                LazyColumn {
                    items(
                        items = resolveLogs.asReversed(),
                        key = ::resolveLogStableKey,
                    ) { entry ->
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

internal sealed interface PlaylistDisplayRow {
    val key: String

    data class Local(
        val localIndex: Int,
        val song: Song,
    ) : PlaylistDisplayRow {
        override val key: String = "local_${song.id}"
    }

    data class Pending(
        val item: PendingPlaylistTrackItem,
    ) : PlaylistDisplayRow {
        override val key: String = "pending_${item.pending.remoteTrack.sourceId}"
    }
}

internal fun mergePlaylistDisplayRows(
    tracks: List<Song>,
    pendingTracks: List<PendingPlaylistTrackItem>,
): List<PlaylistDisplayRow> {
    if (pendingTracks.isEmpty()) {
        return tracks.mapIndexed { index, song -> PlaylistDisplayRow.Local(index, song) }
    }
    val pendingByPosition = pendingTracks
        .sortedBy { it.pending.position }
        .groupBy { it.pending.position.coerceAtLeast(0) }
    val lastPosition = maxOf(
        tracks.size + pendingTracks.size - 1,
        pendingByPosition.keys.maxOrNull() ?: -1,
    )
    val rows = ArrayList<PlaylistDisplayRow>(tracks.size + pendingTracks.size)
    var localIndex = 0
    for (position in 0..lastPosition) {
        val pendingAtPosition = pendingByPosition[position].orEmpty()
        if (pendingAtPosition.isNotEmpty()) {
            pendingAtPosition.forEach { rows += PlaylistDisplayRow.Pending(it) }
        } else if (localIndex < tracks.size) {
            rows += PlaylistDisplayRow.Local(localIndex, tracks[localIndex])
            localIndex++
        }
    }
    while (localIndex < tracks.size) {
        rows += PlaylistDisplayRow.Local(localIndex, tracks[localIndex])
        localIndex++
    }
    return rows
}

private data class PlaylistFastScrollEntry(
    val key: String,
    val title: String,
)

@Composable
private fun PlaylistTrackList(
    playlist: Playlist,
    headerTopInset: Dp,
    onHeaderCollapse: ((Float) -> Unit)?,
    tracks: List<Song>,
    showCovers: Boolean,
    onlineTracks: List<RemoteTrack>,
    pendingTracks: List<PendingPlaylistTrackItem> = emptyList(),
    recommendations: PlaylistRecommendationsUi = PlaylistRecommendationsUi(),
    onRecommendationPlay: (RemoteTrack) -> Unit = {},
    onRecommendationAdd: (RemoteTrack) -> Unit = {},
    onRecommendationsRefresh: () -> Unit = {},
    onDismissRecommendationMessage: () -> Unit = {},
    onlineLoading: Boolean,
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
    onDownloadPlaylist: (() -> Unit)? = null,
    onlinePlaylistCanDelete: Boolean = false,
    playingSongId: Long?,
    isOnlineOnly: Boolean = false,
    onShowResolveLogs: () -> Unit = {},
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
    val reorderState = rememberReorderState(onMove = onMove, onDrop = onDrop)
    val displayRows = remember(tracks, pendingTracks) {
        mergePlaylistDisplayRows(tracks, pendingTracks)
    }
    val fastScrollItems = remember(displayRows, onlineTracks) {
        displayRows.map { row ->
            when (row) {
                is PlaylistDisplayRow.Local -> PlaylistFastScrollEntry(row.key, row.song.title)
                is PlaylistDisplayRow.Pending -> PlaylistFastScrollEntry(
                    row.key,
                    row.item.pending.remoteTrack.title,
                )
            }
        } + onlineTracks.map { track -> PlaylistFastScrollEntry("online_${track.sourceId}", track.title) }
    }
    val locale = LocalConfiguration.current.locales[0]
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
        items = fastScrollItems,
        itemKey = PlaylistFastScrollEntry::key,
        itemToLazyIndex = { it + 1 },
        labelForItem = { item, _, _ -> unicodeBucket(item.title, locale) },
        isEnabled = reorderState.draggingIndex == null,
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
                tracks = tracks,
                onlineTracks = onlineTracks,
                onlineTrackCount = onlineTracks.size + pendingTracks.size,
                selectionActive = selectionActive,
                fastScrollDragging = isFastScrollbarDragging,
                onPlay = onPlay,
                onShuffle = onShuffle,
                onAddMusic = onAddMusic,
                onDelete = onDelete,
                onShowImportLog = onShowImportLog,
                onChangeCover = onChangeCover,
                onRename = onRename,
                onShare = onShare,
                onOpenCrossSync = onOpenCrossSync,
                onDownloadPlaylist = onDownloadPlaylist,
                onlinePlaylistCanDelete = onlinePlaylistCanDelete,
                isOnlineOnly = isOnlineOnly,
                onShowResolveLogs = onShowResolveLogs,
                onlinePlaylistInLibrary = onlinePlaylistInLibrary,
                onlinePlaylistLibraryUpdating = onlinePlaylistLibraryUpdating,
                onToggleOnlinePlaylistLibrary = onToggleOnlinePlaylistLibrary,
                hasResolveLogs = hasResolveLogs,
            )
        }
        if (tracks.isEmpty() && onlineTracks.isEmpty() && pendingTracks.isEmpty()) {
            if (onlineLoading) {
                items(8, key = { "online_skeleton_$it" }) { index ->
                    OnlineTrackSkeletonRow(index = index)
                }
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
        itemsIndexed(displayRows, key = { _, row -> row.key }) { displayIndex, row ->
            when (row) {
                is PlaylistDisplayRow.Local -> {
                    val dragging = pendingTracks.isEmpty() && reorderState.isDragging(row.localIndex)
                    PlaylistTrackRow(
                        index = displayIndex,
                        song = row.song,
                        showCover = showCovers,
                        dragging = dragging,
                        unavailable = row.song.id in unavailableSongIds,
                        recovery = recoveries[row.song.id],
                        isCurrent = row.song.id == playingSongId,
                        selected = row.song.id in selectedSongIds,
                        selectionRun = if (selectionActive) {
                            selectionRun(
                                selected = row.song.id in selectedSongIds,
                                previousSelected = displayRows.getOrNull(displayIndex - 1)
                                    .isSelectedRow(selectedSongIds, selectedPendingIds),
                                nextSelected = displayRows.getOrNull(displayIndex + 1)?.isSelectedRow(selectedSongIds, selectedPendingIds)
                                    ?: (displayIndex == displayRows.lastIndex &&
                                        onlineTracks.firstOrNull()?.sourceId in selectedOnlineTrackIds),
                            )
                        } else {
                            SelectionRun.NONE
                        },
                        onClick = {
                            if (selectionActive) onToggleSongSelection(row.song.id) else onSongClick(row.song.id)
                        },
                        onOptions = { onSongOptions(row.song) },
                        reorderModifier = if (!selectionActive && pendingTracks.isEmpty()) {
                            Modifier.reorderHandle(reorderState, row.localIndex)
                        } else {
                            Modifier
                        },
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    0,
                                    reorderState.offsetFor(row.localIndex).roundToInt(),
                                )
                            }
                            .zIndex(if (dragging) 1f else 0f)
                            .testTag("playlist_track_${row.localIndex}"),
                    )
                }
                is PlaylistDisplayRow.Pending -> {
                    val downloadId = row.item.pending.downloadId
                    PendingTrackRow(
                        index = displayIndex,
                        item = row.item,
                        showCover = showCovers,
                        selected = downloadId in selectedPendingIds,
                        selectionRun = if (selectionActive) {
                            selectionRun(
                                selected = downloadId in selectedPendingIds,
                                previousSelected = displayRows.getOrNull(displayIndex - 1)
                                    .isSelectedRow(selectedSongIds, selectedPendingIds),
                                nextSelected = displayRows.getOrNull(displayIndex + 1)
                                    .isSelectedRow(selectedSongIds, selectedPendingIds),
                            )
                        } else {
                            SelectionRun.NONE
                        },
                        onClick = {
                            when {
                                selectionActive -> onTogglePendingSelection(downloadId)
                                row.item.isStopped -> onPendingOptions(row.item)
                            }
                        },
                        onOptions = { onPendingOptions(row.item) },
                        onRetry = { onRetryPendingTrack(row.item) },
                        onRemove = { onRemovePendingTrack(row.item.pending) },
                        modifier = Modifier
                            .animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects())
                            .testTag("pending_track_$downloadId"),
                    )
                }
            }
        }
        if (onlineTracks.isNotEmpty()) {
            itemsIndexed(onlineTracks, key = { _, track -> "online_${track.sourceId}" }) { index, track ->
                OnlineTrackRow(
                    index = displayRows.size + index,
                    track = track,
                    showCover = showCovers,
                    isCurrent = playingSongId == onlineTrackPlaybackSongId(track),
                    selected = track.sourceId in selectedOnlineTrackIds,
                    selectionRun = if (selectionActive) {
                        selectionRun(
                            selected = track.sourceId in selectedOnlineTrackIds,
                            previousSelected = if (index == 0) {
                                displayRows.lastOrNull().isSelectedRow(selectedSongIds, selectedPendingIds)
                            } else {
                                onlineTracks[index - 1].sourceId in selectedOnlineTrackIds
                            },
                            nextSelected = onlineTracks.getOrNull(index + 1)?.sourceId in selectedOnlineTrackIds,
                        )
                    } else {
                        SelectionRun.NONE
                    },
                    onClick = {
                        if (selectionActive) onToggleOnlineTrackSelection(track.sourceId) else onOnlineTrackClick(track)
                    },
                    onOptions = { onOnlineOptions(track) },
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
    playlist: Playlist,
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
    onDownloadPlaylist: (() -> Unit)? = null,
    onlinePlaylistCanDelete: Boolean = false,
    isOnlineOnly: Boolean = false,
    onlinePlaylistInLibrary: Boolean? = null,
    onlinePlaylistLibraryUpdating: Boolean = false,
    onToggleOnlinePlaylistLibrary: () -> Unit = {},
    onShowResolveLogs: () -> Unit = {},
    hasResolveLogs: Boolean = false,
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
        artwork = playlistCoverModel(playlist, tracks, onlineTracks),
        trackCount = totalTracks,
        durationMs = durationMs,
        liked = liked,
        enabled = !selectionActive,
        fastScrollDragging = fastScrollDragging,
        onlineInLibrary = onlinePlaylistInLibrary,
        onlineLibraryUpdating = onlinePlaylistLibraryUpdating,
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
    StyledPlaylistHeader(ui, actions)
    if (showActionsSheet) {
        if (isOnlineOnly) {
            OnlinePlaylistActionsSheet(
                title = playlist.name,
                songCount = totalTracks,
                artworkModel = playlist.customArtworkUri ?: onlineTracks.firstOrNull()?.thumbnailUrl,
                downloadAvailable = onDownloadPlaylist != null && onlineTracks.isNotEmpty(),
                crossSyncEnabled = onOpenCrossSync != null,
                deleteAvailable = onlinePlaylistCanDelete,
                onPlay = onPlay,
                onDownload = { onDownloadPlaylist?.invoke() },
                onCrossSync = { onOpenCrossSync?.invoke() },
                onShare = onShare,
                onDelete = onDelete,
                onDismiss = { showActionsSheet = false },
            )
        } else {
            PlaylistActionsSheet(
                playlist = playlist.copy(trackCount = totalTracks),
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
    artworkUri = customArtworkUri ?: artworkUris.firstOrNull(),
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

private fun buildM3u(tracks: List<Song>, onlineTracks: List<RemoteTrack>): String = buildString {
    appendLine("#EXTM3U")
    tracks.forEach { song ->
        appendLine("#EXTINF:${song.durationMs / 1_000},${song.artist} - ${song.title}")
        appendLine(song.sourceUri)
    }
    onlineTracks.forEach { track ->
        append("#EXTINF:${track.durationMs / 1_000},")
        if (!track.artist.isNullOrBlank()) append(track.artist).append(" - ")
        appendLine(track.title)
        appendLine(track.sourceUrl)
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
    showCover: Boolean,
    isCurrent: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
    selectionRun: SelectionRun = SelectionRun.NONE,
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
                if (isCurrent) stateDescription = "Currently playing"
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
                    append(track.artist ?: "YouTube Music")
                    if (track.durationMs > 0L) append(" · ${formatDuration(track.durationMs)}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        InamiTooltip("Track options") {
            IconButton(onClick = onOptions, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Track options")
            }
        }
    }
}


private fun PlaylistDisplayRow?.isSelectedRow(selectedSongIds: Set<Long>, selectedPendingIds: Set<String>): Boolean =
    when (this) {
        is PlaylistDisplayRow.Local -> song.id in selectedSongIds
        is PlaylistDisplayRow.Pending -> item.pending.downloadId in selectedPendingIds
        null -> false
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
    val libraryTracks = flowOf(
        PagingData.from(
            sampleSongs.map { song ->
                SongListItem(
                    id = song.id,
                    title = song.title,
                    artist = song.artist,
                    album = song.album,
                    durationMs = song.durationMs,
                    artworkUri = song.artworkUri,
                )
            },
        ),
    ).collectAsLazyPagingItems()
    InamiTheme {
        PlaylistBuilderContent(
            detail = PlaylistDetailState(
                loaded = true,
                playlist = Playlist(1, "Synthwave Mix", 0),
                tracks = sampleSongs,
            ),
            libraryTracks = libraryTracks,
            availablePlaylists = emptyList(),
            onAddSongToPlaylist = { _, _ -> },
            onAddOnlineTrackToPlaylist = { _, _ -> },
            onPlaySelection = { _, _ -> },
            onRemoveSelection = { _, _ -> },
            onRenamePlaylist = {},
            onSetCover = {},
            songActions = SongSheetActions(
                onPlaySongNext = {},
                onPlayOnlineNext = {},
                onRecycleSong = {},
                onDownload = { _, _ -> },
                onGoToArtist = {},
                onGoToAlbum = {},
                onGoToOnlineArtist = {},
                onSongProperties = {},
                onOnlineProperties = {},
            ),
            onNavigateUp = {},
            onSongClick = {},
            onMoveTrack = { _, _ -> },
            onCommitReorder = {},
            onRemoveFromPlaylist = {},
            onAddToPlaylist = {},
            onDeletePlaylist = {},
            onOnlineTrackClick = {},
            showCovers = false,
            playingSongId = 1,
        )
    }
}

package com.tanos.inami.feature.library.playlist

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.MissingSongRecoveryState
import com.tanos.inami.data.ResolveLogEntry
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.feature.library.browse.EmptyState
import com.tanos.inami.feature.library.browse.LoadingState
import com.tanos.inami.feature.library.tageditor.BulkTagEditSheet
import com.tanos.inami.model.OnlineService
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.service
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

@Composable
internal fun PlaylistBuilderContent(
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
    onKeepOffline: ((Boolean) -> Unit)? = null,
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
    onReAddOnline: ((RemoteTrack) -> Unit)? = null,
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
    var editingTagsOf by remember { mutableStateOf<Set<Long>?>(null) }
    val backendPolicy = com.tanos.inami.app.LocalBackendUiPolicy.current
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
                pinId = detail.onlineId ?: detail.playlist.id.toString(),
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
                onKeepOffline = onKeepOffline,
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
                unavailableTrackIds = detail.unavailableTrackIds,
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
                onOnlineTrackClick = { track ->
                    if (track.sourceId in detail.unavailableTrackIds) onlineOptions = track else onOnlineTrackClick(track)
                },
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
                    val downloadable = selectedOnlineTracks.filterNot { it.sourceId in savedTrackIds || it.sourceId in detail.unavailableTrackIds }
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
                    if (selectedSongs.isNotEmpty() && backendPolicy.localFiles) {
                        add(SelectionAction("Edit tags", Icons.Filled.Edit) { editingTagsOf = selectedSongs.mapTo(HashSet(), Song::id) })
                    }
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

    editingTagsOf?.let { songIds ->
        BulkTagEditSheet(
            songIds = songIds,
            onDismiss = { started ->
                editingTagsOf = null
                if (started) clearSelection()
            },
        )
    }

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
        val onRemovedServer = song.streamSourceBackend == StreamSource.SERVER
        SongOptionsSheet(
            title = song.title,
            subtitle = song.artist.takeIf { it.isNotBlank() },
            tertiary = missingSongStatusText(recovery, onRemovedServer, inMenu = true),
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
                    val label = if (onRemovedServer) "Re-add as online entry" else "Add as online entry"
                    add(SheetOption(label, Icons.Filled.Cloud) { onAddMissingAsOnline(song) })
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

    onlineOptions?.takeIf { it.sourceId in detail.unavailableTrackIds }?.let { track ->
        val recoveryKey = onlineTrackPlaybackSongId(track)
        val recovery = detail.recoveries[recoveryKey]
        SongOptionsSheet(
            title = track.title,
            subtitle = track.artist,
            tertiary = missingSongStatusText(recovery, onRemovedServer = true, inMenu = true),
            artworkModel = track.thumbnailUrl,
            options = buildList {
                if (onReAddOnline != null && !recovery.isRecovering) {
                    add(SheetOption("Re-add as online entry", Icons.Filled.Cloud) { onReAddOnline(track) })
                }
                track.artist?.takeIf { it.isNotBlank() }?.let { artist ->
                    add(SheetOption("Go to artist", Icons.Filled.Person) { songActions.onGoToArtist(artist) })
                }
                add(SheetOption("Select", Icons.Filled.CheckCircle) { selectedOnlineTrackIds = selectedOnlineTrackIds + track.sourceId })
                if (canRemoveSongs) {
                    add(SheetOption("Remove from playlist", Icons.Filled.RemoveCircleOutline) {
                        onDismissRecovery(recoveryKey)
                        onRemoveSelection(emptySet(), setOf(track.sourceId))
                    })
                }
            },
            onDismiss = { onlineOptions = null },
        )
    }

    onlineOptions?.takeIf { it.sourceId !in detail.unavailableTrackIds }?.let { track ->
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
            items = availablePlaylists.toPickerItems(),
            onSelect = { item ->
                onAddSongToPlaylist(item.id.toLong(), song)
                playlistPickerSong = null
            },
            onDismiss = { playlistPickerSong = null },
        )
    }

    playlistPickerOnlineTrack?.let { track ->
        PlaylistPickerSheet(
            items = availablePlaylists.toPickerItems(),
            onSelect = { item ->
                onAddOnlineTrackToPlaylist(item.id.toLong(), track)
                playlistPickerOnlineTrack = null
            },
            onDismiss = { playlistPickerOnlineTrack = null },
        )
    }

    if (showSelectionPlaylistPicker) {
        PlaylistPickerSheet(
            items = availablePlaylists.toPickerItems(),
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
        RemoveSongsDialog(
            text = if (isOnlineOnly || (detail.crossSyncLink != null && !detail.crossSyncLink.followOnly)) {
                "They leave this playlist here and on ${onlineService.label}. Downloaded songs stay in your library."
            } else {
                "They leave this playlist, but stay in your library."
            },
            onRemove = {
                selectedPending.forEach { onRemovePendingTrack(it.pending) }
                onRemoveSelection(
                    selectedSongIds,
                    selectedOnlineTrackIds + selectedPending.map { it.pending.remoteTrack.sourceId },
                )
                showRemoveSelectionConfirmation = false
                clearSelection()
            },
            onDismiss = { showRemoveSelectionConfirmation = false },
        )
    }

    if (showRename && detail.playlist != null) {
        RenamePlaylistDialog(
            name = detail.playlist.name,
            onRename = onRenamePlaylist,
            onDismiss = { showRename = false },
        )
    }

    if (showCoverPicker) {
        ChangeCoverDialog(
            detail = detail,
            onSetCover = onSetCover,
            onPickImage = { imagePicker.launch(arrayOf("image/*")) },
            onDismiss = { showCoverPicker = false },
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
        DeletePlaylistDialog(
            text = if (isOnlineOnly && onOpenCrossSync != null) {
                onlineService.deleteOnlineText(localStays = true)
            } else if (detail.crossSyncLink?.let { it.fromYouTubeMusic && it.editsOnline } == true) {
                onlineService.deleteEverywhereText()
            } else if (isOnlineOnly) {
                onlineService.deleteOnlineText(localStays = false)
            } else {
                "This removes the playlist, but keeps its songs in your library."
            },
            onDelete = onDeletePlaylist,
            onDismiss = { showDeleteConfirmation = false },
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
        ResolveLogsDialog(resolveLogs, onDismiss = { showResolveLogs = false })
    }
}

internal fun PlaylistDisplayRow?.isSelected(songIds: Set<Long>, trackIds: Set<String>, pendingIds: Set<String>): Boolean =
    when (this) {
        is PlaylistDisplayRow.Local -> song.id in songIds
        is PlaylistDisplayRow.Online -> track.sourceId in trackIds
        is PlaylistDisplayRow.Pending -> item.pending.downloadId in pendingIds
        null -> false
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

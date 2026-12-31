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
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.tanos.inami.common.countOf
import com.tanos.inami.data.MissingSongRecoveryState
import com.tanos.inami.data.ResolveLogEntry
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SheetAction
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.designsystem.util.setSaver
import com.tanos.inami.feature.library.browse.EmptyState
import com.tanos.inami.feature.library.browse.LoadingState
import com.tanos.inami.feature.library.browse.SongDeleteDialogs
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
    var showDeleteConfirmation by rememberSaveable { mutableStateOf(false) }
    var showImportLog by remember { mutableStateOf(false) }
    var showResolveLogs by remember { mutableStateOf(false) }
    var songOptions by remember { mutableStateOf<Song?>(null) }
    var deletingSong by remember { mutableStateOf<Song?>(null) }
    var onlineOptions by remember { mutableStateOf<RemoteTrack?>(null) }
    var playlistPickerSong by remember { mutableStateOf<Song?>(null) }
    var playlistPickerOnlineTrack by remember { mutableStateOf<RemoteTrack?>(null) }
    var showSelectionPlaylistPicker by rememberSaveable { mutableStateOf(false) }
    var showRemoveSelectionConfirmation by rememberSaveable { mutableStateOf(false) }
    var selectedSongIds by rememberSaveable(stateSaver = setSaver()) { mutableStateOf<Set<Long>>(emptySet()) }
    var selectedOnlineTrackIds by rememberSaveable(stateSaver = setSaver()) { mutableStateOf<Set<String>>(emptySet()) }
    var selectedPendingIds by rememberSaveable(stateSaver = setSaver()) { mutableStateOf<Set<String>>(emptySet()) }
    var pendingOptions by remember { mutableStateOf<PendingPlaylistTrackItem?>(null) }
    var retryItems by remember { mutableStateOf<List<PendingPlaylistTrackItem>>(emptyList()) }
    var showRename by rememberSaveable { mutableStateOf(false) }
    var showCoverPicker by rememberSaveable { mutableStateOf(false) }
    var showShareOptions by rememberSaveable { mutableStateOf(false) }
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

    // Until the songs are back after a rotation, an empty list says nothing about the selection.
    val songsKnown = detail.loaded && !detail.onlineLoading
    LaunchedEffect(detail.pendingTracks, songsKnown) {
        if (!songsKnown) return@LaunchedEffect
        selectedPendingIds = selectedPendingIds.intersect(
            detail.pendingTracks.mapTo(hashSetOf()) { it.pending.downloadId },
        )
    }
    LaunchedEffect(detail.tracks, detail.onlineTracks, songsKnown) {
        if (!songsKnown) return@LaunchedEffect
        selectedSongIds = selectedSongIds.intersect(detail.tracks.mapTo(hashSetOf(), Song::id))
        selectedOnlineTrackIds = selectedOnlineTrackIds.intersect(
            detail.onlineTracks.mapTo(hashSetOf(), RemoteTrack::sourceId),
        )
    }
    BackHandler(enabled = selectionActive) { clearSelection() }
    // Selecting pauses the playlist's order, so rows never move under the user's finger mid-selection.
    var frozenRows by remember { mutableStateOf<List<PlaylistDisplayRow>?>(null) }
    LaunchedEffect(selectionActive, songsKnown) { frozenRows = if (selectionActive && songsKnown) orderedRows else null }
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

    fun artistAction(credit: String?): SheetAction? = credit?.takeIf(String::isNotBlank)?.let { artist ->
        SheetAction("Go to artist", Icons.Rounded.Person) { songActions.onGoToArtist(artist) }
    }

    fun removeAction(onRemove: () -> Unit) =
        SheetAction("Remove from playlist", Icons.Rounded.RemoveCircleOutline, destructive = true, onClick = onRemove)

    songOptions?.let { song ->
        SongOptionsSheet(
            title = song.title,
            subtitle = listOf(song.artist, song.album).filter(String::isNotBlank).joinToString(" · "),
            artworkModel = song.artworkUri,
            primary = listOf(
                SheetAction("Play", Icons.Rounded.PlayArrow, emphasized = true) { onSongClick(song.id) },
                SheetAction("Play next", Icons.AutoMirrored.Rounded.QueueMusic) { songActions.onPlaySongNext(song) },
                SheetAction("Add to playlist", Icons.AutoMirrored.Rounded.PlaylistAdd, shortLabel = "Playlist") {
                    playlistPickerSong = song
                },
            ),
            groups = listOf(
                listOfNotNull(
                    artistAction(song.artist),
                    SheetAction("Go to album", Icons.Rounded.Album) { songActions.onGoToAlbum(song) }
                        .takeIf { song.album.isNotBlank() || song.albumId != null },
                ),
                buildList {
                    if (backendPolicy.localFiles) {
                        add(SheetAction("Show properties", Icons.Rounded.Info) { songActions.onSongProperties(song.id) })
                    }
                    add(SheetAction("Select", Icons.Rounded.CheckCircle) { selectedSongIds = selectedSongIds + song.id })
                    if (backendPolicy.localFiles) add(SheetAction("Share", Icons.Rounded.Share) { shareSongFile(context, song) })
                },
                buildList {
                    add(removeAction { onRemoveFromPlaylist(song.id) })
                    if (backendPolicy.recycleSongs) {
                        add(SheetAction("Delete", Icons.Rounded.DeleteOutline, destructive = true) { deletingSong = song })
                    }
                },
            ),
            onDismiss = { songOptions = null },
        )
    }

    deletingSong?.let { song ->
        SongDeleteDialogs(
            song = song,
            onDelete = { onResult -> songActions.onRecycleSong(song, onResult) },
            onForceDelete = { songActions.onForceDeleteSong(song) },
            onCancel = { deletingSong = null },
            onDone = { deletingSong = null },
        )
    }

    missingSongOptions?.let { song ->
        val recovery = detail.recoveries[song.id]
        val onRemovedServer = song.streamSourceBackend == StreamSource.SERVER
        SongOptionsSheet(
            title = song.title,
            subtitle = song.artist,
            status = missingSongStatusText(recovery, onRemovedServer, inMenu = true),
            statusIsError = recovery is MissingSongRecoveryState.Failed,
            artworkModel = song.artworkUri,
            primary = buildList {
                if (onRecoverMissingSong != null && backendPolicy.localFiles && !recovery.isRecovering) {
                    val failed = recovery is MissingSongRecoveryState.Failed
                    add(
                        SheetAction(
                            if (failed) "Try downloading again" else "Download and add back",
                            Icons.Rounded.Download,
                            shortLabel = if (failed) "Try again" else "Download",
                            emphasized = true,
                        ) { onRecoverMissingSong(song) },
                    )
                }
                if (onAddMissingAsOnline != null && !recovery.isRecovering) {
                    add(
                        SheetAction(
                            if (onRemovedServer) "Re-add as online entry" else "Add as online entry",
                            Icons.Rounded.Cloud,
                            shortLabel = "Use online",
                        ) { onAddMissingAsOnline(song) },
                    )
                }
            },
            groups = listOf(
                listOfNotNull(
                    artistAction(song.artist),
                    SheetAction("Select", Icons.Rounded.CheckCircle) { selectedSongIds = selectedSongIds + song.id },
                ),
                listOf(
                    removeAction {
                        onDismissRecovery(song.id)
                        onRemoveFromPlaylist(song.id)
                    },
                ),
            ),
            onDismiss = { missingSongOptions = null },
        )
    }

    pendingOptions?.let { item ->
        val track = item.pending.remoteTrack
        SongOptionsSheet(
            title = track.title,
            subtitle = track.artist ?: track.service.label,
            status = item.failureReason.takeIf { item.isStopped },
            statusIsError = true,
            artworkModel = track.thumbnailUrl,
            primary = buildList {
                if (item.isStopped) {
                    add(
                        SheetAction("Retry download", Icons.Rounded.Refresh, shortLabel = "Retry", emphasized = true) {
                            retryItems = listOf(item)
                        },
                    )
                }
                if (streamingEnabled) {
                    add(
                        SheetAction("Play online", Icons.Rounded.PlayArrow, emphasized = !item.isStopped) { onOnlineTrackClick(track) },
                    )
                }
            },
            groups = listOf(
                listOfNotNull(
                    artistAction(track.artist),
                    SheetAction("Select", Icons.Rounded.CheckCircle) {
                        selectedPendingIds = selectedPendingIds + item.pending.downloadId
                    },
                    SheetAction(if (item.isStopped) "Dismiss error" else "Stop download", Icons.Rounded.Close) {
                        onRemovePendingTrack(item.pending)
                    },
                ),
                buildList {
                    if (canRemoveSongs) {
                        add(
                            removeAction {
                                onRemovePendingTrack(item.pending)
                                onRemoveSelection(emptySet(), setOf(track.sourceId))
                            },
                        )
                    }
                },
            ),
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
        val unavailable = track.sourceId in detail.unavailableTrackIds
        val recoveryKey = onlineTrackPlaybackSongId(track)
        val recovery = detail.recoveries[recoveryKey]
        SongOptionsSheet(
            title = track.title,
            subtitle = track.artist ?: track.service.label,
            status = if (unavailable) missingSongStatusText(recovery, onRemovedServer = true, inMenu = true) else null,
            statusIsError = recovery is MissingSongRecoveryState.Failed,
            artworkModel = track.thumbnailUrl,
            primary = buildList {
                if (unavailable) {
                    if (onReAddOnline != null && !recovery.isRecovering) {
                        add(SheetAction("Re-add as online entry", Icons.Rounded.Cloud, emphasized = true) { onReAddOnline(track) })
                    }
                } else {
                    add(SheetAction("Play", Icons.Rounded.PlayArrow, emphasized = true) { onOnlineTrackClick(track) })
                    add(SheetAction("Play next", Icons.AutoMirrored.Rounded.QueueMusic) { songActions.onPlayOnlineNext(track) })
                    add(
                        SheetAction("Add to playlist", Icons.AutoMirrored.Rounded.PlaylistAdd, shortLabel = "Playlist") {
                            playlistPickerOnlineTrack = track
                        },
                    )
                }
            },
            groups = listOf(
                buildList {
                    if (!unavailable && songActions.onDownload != null && track.sourceId !in savedTrackIds) {
                        add(SheetAction("Download", Icons.Rounded.Download) { songActions.onDownload.invoke(listOf(track)) })
                    }
                },
                listOfNotNull(artistAction(track.artist)),
                buildList {
                    if (!unavailable) {
                        add(SheetAction("Show properties", Icons.Rounded.Info) { songActions.onOnlineProperties(track) })
                    }
                    add(
                        SheetAction("Select", Icons.Rounded.CheckCircle) {
                            selectedOnlineTrackIds = selectedOnlineTrackIds + track.sourceId
                        },
                    )
                    if (!unavailable) add(SheetAction("Share", Icons.Rounded.Share) { shareOnlineTrack(context, track) })
                },
                buildList {
                    if (canRemoveSongs) {
                        add(
                            removeAction {
                                if (unavailable) onDismissRecovery(recoveryKey)
                                onRemoveSelection(emptySet(), setOf(track.sourceId))
                            },
                        )
                    }
                },
            ),
            onDismiss = { onlineOptions = null },
        )
    }

    playlistPickerSong?.let { song ->
        PlaylistPickerSheet(
            items = availablePlaylists.toPickerItems(),
            subtitle = song.pickerSubtitle(),
            songId = song.id,
            onAdd = { playlistIds ->
                playlistIds.forEach { onAddSongToPlaylist(it, song) }
                playlistPickerSong = null
            },
            onDismiss = { playlistPickerSong = null },
        )
    }

    playlistPickerOnlineTrack?.let { track ->
        PlaylistPickerSheet(
            items = availablePlaylists.toPickerItems(),
            subtitle = listOfNotNull(track.title, track.artist).joinToString(" · "),
            onAdd = { playlistIds ->
                playlistIds.forEach { onAddOnlineTrackToPlaylist(it, track) }
                playlistPickerOnlineTrack = null
            },
            onDismiss = { playlistPickerOnlineTrack = null },
        )
    }

    if (showSelectionPlaylistPicker) {
        PlaylistPickerSheet(
            items = availablePlaylists.toPickerItems(),
            subtitle = countOf(selectedSongs.size + selectedOnlineTracks.size, "song"),
            onAdd = { playlistIds ->
                playlistIds.forEach { playlistId ->
                    selectedSongs.forEach { song -> onAddSongToPlaylist(playlistId, song) }
                    selectedOnlineTracks.forEach { track -> onAddOnlineTrackToPlaylist(playlistId, track) }
                }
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
        ChangeCoverSheet(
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
            songs = if (!songsKnown && detail.tracks.isEmpty() && detail.onlineTracks.isEmpty()) {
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
            name = detail.playlist?.name,
            text = if (isOnlineOnly && onOpenCrossSync != null) {
                onlineService.deleteOnlineText(localStays = true)
            } else if (detail.crossSyncLink?.let { it.fromYouTubeMusic && it.editsOnline } == true) {
                onlineService.deleteEverywhereText()
            } else if (isOnlineOnly) {
                onlineService.deleteOnlineText(localStays = false)
            } else {
                "The playlist is gone for good. Its songs stay in your library."
            },
            onDelete = onDeletePlaylist,
            onDismiss = { showDeleteConfirmation = false },
        )
    }

    if (showImportLog) {
        detail.playlist?.importLog?.let { log ->
            PlaylistImportReportSheet(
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
                onRecycleSong = { _, _ -> },
                onForceDeleteSong = {},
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

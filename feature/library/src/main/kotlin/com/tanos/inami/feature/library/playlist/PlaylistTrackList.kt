package com.tanos.inami.feature.library.playlist

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.tanos.inami.data.MissingSongRecoveryState
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.library.browse.InamiFastScrollbar
import com.tanos.inami.feature.library.browse.SelectionRun
import com.tanos.inami.feature.library.browse.animateSelectionRunCorners
import com.tanos.inami.feature.library.browse.selectionRun
import com.tanos.inami.model.OnlineService
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.SpotifyPlaylistLink
import com.tanos.inami.model.service
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged

internal val LocalAutoPlaylistPlays = compositionLocalOf { emptyMap<String, Int>() }

private fun StringBuilder.appendPlays(plays: Int?) {
    if (plays == null) return
    append(if (plays == 1) "1 play · " else "$plays plays · ")
}

@Composable
internal fun PlaylistTrackList(
    pinId: String,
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
    onKeepOffline: ((Boolean) -> Unit)? = null,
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
    unavailableTrackIds: Set<String> = emptySet(),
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
                pinId = pinId,
                artworkModel = artworkModel,
                tracks = tracks,
                onlineTracks = onlineTracks,
                onlineTrackCount = onlineTracks.size + pendingTracks.size,
                selectionActive = selectionActive,
                fastScrollDragging = isFastScrollbarDragging,
                offline = offline,
                onKeepOffline = onKeepOffline,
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
                        onOptions = {
                            if (selectionActive) onToggleSongSelection(row.song.id) else onSongOptions(row.song)
                        },
                        selecting = selectionActive,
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
                        onOptions = {
                            if (selectionActive) onTogglePendingSelection(downloadId) else onPendingOptions(row.item)
                        },
                        onRetry = { onRetryPendingTrack(row.item) },
                        reorderModifier = handle,
                        modifier = moving.testTag("pending_track_$downloadId"),
                    )
                }
                is PlaylistDisplayRow.Online -> OnlineTrackRow(
                    index = index,
                    track = row.track,
                    downloaded = row.localSong != null,
                    unavailable = row.localSong == null && row.track.sourceId in unavailableTrackIds,
                    recovery = recoveries[onlineTrackPlaybackSongId(row.track)],
                    showCover = showCovers,
                    isCurrent = playingSongId == (row.localSong?.id ?: onlineTrackPlaybackSongId(row.track)),
                    selected = selected,
                    selectionRun = run,
                    onClick = {
                        if (selectionActive) onToggleOnlineTrackSelection(row.track.sourceId) else onOnlineTrackClick(row.track)
                    },
                    onOptions = {
                        if (selectionActive) onToggleOnlineTrackSelection(row.track.sourceId) else onOnlineOptions(row.track)
                    },
                    selecting = selectionActive,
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
    selecting: Boolean = false,
) {
    val corners = animateSelectionRunCorners(
        run = if (selected && selectionRun == SelectionRun.NONE) SelectionRun.SINGLE else selectionRun,
        restingCorner = PlaylistRowCorner,
    )
    val contentAlpha by animateMissingSongAlpha(unavailable, recovery)
    val onRemovedServer = song.streamSourceBackend == StreamSource.SERVER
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
                    unavailable -> stateDescription = missingSongStatusText(recovery, onRemovedServer)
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
                MissingSongStatusLine(recovery, onRemovedServer = onRemovedServer)
            }
        }
        AnimatedVisibility(visible = unavailable) {
            MissingSongIndicator(recovery)
        }
        RowMenuSlot(selecting) {
            InamiTooltip("Track options") {
                IconButton(onClick = onOptions, modifier = reorderModifier, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Track options")
                }
            }
        }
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
                    .background(color, cardShapes.extraSmall),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier
                    .fillMaxWidth(0.55f)
                    .height(14.dp)
                    .background(color, cardShapes.small),
            )
            Box(
                Modifier
                    .fillMaxWidth(0.35f)
                    .height(11.dp)
                    .background(color.copy(alpha = alpha * 0.7f), cardShapes.small),
            )
        }
        Box(Modifier.padding(12.dp).size(20.dp).background(color, cardShapes.medium))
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
    unavailable: Boolean = false,
    recovery: MissingSongRecoveryState? = null,
    selectionRun: SelectionRun = SelectionRun.NONE,
    selecting: Boolean = false,
    reorderModifier: Modifier = Modifier,
) {
    val contentAlpha by animateMissingSongAlpha(unavailable, recovery)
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
                    unavailable -> stateDescription = missingSongStatusText(recovery, onRemovedServer = true)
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
            modifier = Modifier.graphicsLayer { alpha = contentAlpha },
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                color = titleColor,
                fontWeight = playlistTrackFontWeight(isCurrent),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = contentAlpha },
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
                modifier = Modifier.graphicsLayer { alpha = contentAlpha },
            )
            AnimatedVisibility(visible = unavailable) {
                MissingSongStatusLine(recovery, onRemovedServer = true)
            }
        }
        AnimatedVisibility(visible = unavailable) {
            MissingSongIndicator(recovery)
        }
        AnimatedVisibility(visible = downloaded) {
            Icon(
                Icons.Rounded.DownloadDone,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 8.dp).size(20.dp),
            )
        }
        RowMenuSlot(selecting) {
            InamiTooltip("Track options") {
                IconButton(onClick = onOptions, modifier = reorderModifier, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Track options")
                }
            }
        }
    }
}

internal val PlaylistRowCorner = 16.dp

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1_000
    return "${totalSeconds / 60}:${(totalSeconds % 60).toString().padStart(2, '0')}"
}

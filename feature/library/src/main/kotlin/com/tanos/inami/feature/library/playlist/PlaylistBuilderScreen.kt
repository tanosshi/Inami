package com.tanos.inami.feature.library.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.library.browse.EmptyState
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.LoadingState
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import com.tanos.inami.model.RemoteTrack
import kotlin.math.roundToInt

@Composable
fun PlaylistBuilderScreen(
    playlistId: Long,
    onNavigateUp: () -> Unit,
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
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
    val libraryTracks by libraryViewModel.tracks.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()

    PlaylistBuilderContent(
        detail = detail,
        libraryTracks = libraryTracks,
        onNavigateUp = onNavigateUp,
        onSongClick = onSongClick,
        onMoveTrack = viewModel::moveTrack,
        onCommitReorder = viewModel::commitReorder,
        onRemoveFromPlaylist = { viewModel.removeFromPlaylist(playlistId, it) },
        onAddToPlaylist = { viewModel.addToPlaylist(playlistId, it) },
        onDeletePlaylist = {
            viewModel.deletePlaylist(playlistId)
            onNavigateUp()
        },
        onOnlineTrackClick = viewModel::playYouTubeMusicTrack,
        playingSongId = playbackState.currentSong?.id,
        isPlaying = playbackState.isPlaying,
        modifier = modifier,
    )
}

@Composable
private fun PlaylistBuilderContent(
    detail: PlaylistDetailState,
    libraryTracks: UiState<List<Song>>,
    onNavigateUp: () -> Unit,
    onSongClick: (Long) -> Unit,
    onMoveTrack: (Int, Int) -> Unit,
    onCommitReorder: () -> Unit,
    onRemoveFromPlaylist: (Long) -> Unit,
    onAddToPlaylist: (List<Long>) -> Unit,
    onDeletePlaylist: () -> Unit,
    onOnlineTrackClick: (RemoteTrack) -> Unit,
    playingSongId: Long? = null,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var showAddMusic by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    var showImportLog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onNavigateUp) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        },
    ) { innerPadding ->
        val content = Modifier.padding(innerPadding).fillMaxSize()
        when {
            !detail.loaded -> LoadingState(content)
            detail.playlist == null -> EmptyState(
                message = "Playlist unavailable",
                hint = "This playlist may have been removed.",
                modifier = content,
            )
            else -> PlaylistTrackList(
                playlist = detail.playlist,
                tracks = detail.tracks,
                onlineTracks = detail.onlineTracks,
                onPlay = {
                    detail.tracks.firstOrNull()?.let { onSongClick(it.id) }
                        ?: detail.onlineTracks.firstOrNull()?.let(onOnlineTrackClick)
                },
                onShuffle = {
                    detail.tracks.randomOrNull()?.let { onSongClick(it.id) }
                        ?: detail.onlineTracks.randomOrNull()?.let(onOnlineTrackClick)
                },
                onAddMusic = { showAddMusic = true },
                onDelete = { showDeleteConfirmation = true },
                onShowImportLog = { showImportLog = true },
                onMove = onMoveTrack,
                onDrop = onCommitReorder,
                onRemove = onRemoveFromPlaylist,
                onSongClick = onSongClick,
                onOnlineTrackClick = onOnlineTrackClick,
                playingSongId = playingSongId,
                isPlaying = isPlaying,
                modifier = content,
            )
        }
    }

    if (showAddMusic) {
        val existingIds = detail.tracks.mapTo(mutableSetOf()) { it.id }
        val available = (libraryTracks as? UiState.Content)?.data.orEmpty()
            .filterNot { it.id in existingIds }
        AlertDialog(
            onDismissRequest = { showAddMusic = false },
            title = { Text("Add music") },
            text = {
                LazyColumn {
                    itemsIndexed(available, key = { _, song -> song.id }) { _, song ->
                        ListItem(
                            headlineContent = { Text(song.title, maxLines = 1) },
                            supportingContent = { Text(song.artist, maxLines = 1) },
                            leadingContent = {
                                ArtworkImage(
                                    model = song.artworkUri,
                                    contentDescription = null,
                                    modifier = Modifier.size(48.dp),
                                    shape = RoundedCornerShape(4.dp),
                                )
                            },
                            modifier = Modifier.clickable { onAddToPlaylist(listOf(song.id)) },
                        )
                    }
                    if (available.isEmpty()) {
                        item { Text("All library tracks are already in this playlist.") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddMusic = false }) { Text("Done") }
            },
        )
    }

    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text("Delete playlist?") },
            text = { Text("This removes the playlist, but keeps its songs in your library.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirmation = false
                    onDeletePlaylist()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirmation = false }) { Text("Cancel") } },
        )
    }

    if (showImportLog) {
        detail.playlist?.importLog?.let { log ->
            PlaylistImportReportDialog(
                playlistName = detail.playlist.name,
                log = log,
                onDismiss = { showImportLog = false },
            )
        }
    }
}

@Composable
private fun PlaylistTrackList(
    playlist: Playlist,
    tracks: List<Song>,
    onlineTracks: List<RemoteTrack>,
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
    playingSongId: Long?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val reorderState = rememberReorderState(onMove = onMove, onDrop = onDrop)
    LazyColumn(modifier = modifier, state = reorderState.listState) {
        item {
            PlaylistHeader(
                playlist = playlist,
                tracks = tracks,
                onlineTracks = onlineTracks,
                onlineTrackCount = onlineTracks.size,
                onPlay = onPlay,
                onShuffle = onShuffle,
                onAddMusic = onAddMusic,
                onDelete = onDelete,
                onShowImportLog = onShowImportLog,
            )
        }
        if (tracks.isEmpty() && onlineTracks.isEmpty()) {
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
        itemsIndexed(tracks, key = { _, song -> song.id }) { index, song ->
            val dragging = reorderState.isDragging(index)
            PlaylistTrackRow(
                index = index,
                song = song,
                dragging = dragging,
                isCurrent = song.id == playingSongId,
                isPlaying = isPlaying,
                onClick = { onSongClick(song.id) },
                onRemove = { onRemove(song.id) },
                reorderModifier = Modifier.reorderHandle(reorderState, index),
                modifier = Modifier
                    .offset { IntOffset(0, reorderState.offsetFor(index).roundToInt()) }
                    .zIndex(if (dragging) 1f else 0f)
                    .testTag("playlist_track_$index"),
            )
        }
        if (onlineTracks.isNotEmpty()) {
            itemsIndexed(onlineTracks, key = { _, track -> "online_${track.sourceId}" }) { _, track ->
                ListItem(
                    modifier = Modifier.clickable { onOnlineTrackClick(track) },
                    headlineContent = { Text(track.title, maxLines = 1) },
                    supportingContent = { Text(track.artist ?: "YouTube Music", maxLines = 1) },
                    leadingContent = {
                        ArtworkImage(
                            model = track.thumbnailUrl,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            shape = RoundedCornerShape(4.dp),
                        )
                    },
                    trailingContent = { Icon(Icons.Filled.PlayArrow, contentDescription = "Play") },
                )
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun PlaylistHeader(
    playlist: Playlist,
    tracks: List<Song>,
    onlineTracks: List<RemoteTrack>,
    onlineTrackCount: Int,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onAddMusic: () -> Unit,
    onDelete: () -> Unit,
    onShowImportLog: () -> Unit,
) {
    var liked by remember { mutableStateOf(false) }
    var optionsExpanded by remember { mutableStateOf(false) }
    val totalTracks = tracks.size + onlineTrackCount
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            ArtworkImage(
                model = playlist.artworkUris.firstOrNull()
                    ?: tracks.firstOrNull()?.artworkUri
                    ?: onlineTracks.firstOrNull()?.thumbnailUrl,
                contentDescription = "${playlist.name} artwork",
                modifier = Modifier.size(160.dp),
                shape = RoundedCornerShape(6.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "$totalTracks ${if (totalTracks == 1) "song" else "songs"}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.offset(x = (-12).dp)) {
                    IconButton(onClick = { liked = !liked }) {
                        Icon(
                            imageVector = if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = if (liked) "Unlike playlist" else "Like playlist",
                        )
                    }
                    IconButton(onClick = onAddMusic) {
                        Icon(Icons.Filled.Add, contentDescription = "Add music")
                    }
                    Box {
                        IconButton(onClick = { optionsExpanded = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Playlist options")
                        }
                        DropdownMenu(expanded = optionsExpanded, onDismissRequest = { optionsExpanded = false }) {
                            if (playlist.importLog != null) {
                                DropdownMenuItem(
                                    text = { Text("Import logs") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null) },
                                    onClick = {
                                        optionsExpanded = false
                                        onShowImportLog()
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Delete playlist") },
                                leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null) },
                                onClick = {
                                    optionsExpanded = false
                                    onDelete()
                                },
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = onPlay,
                enabled = totalTracks > 0,
                modifier = Modifier.weight(1f).height(42.dp),
                shape = RoundedCornerShape(21.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Play", fontSize = 16.sp)
            }
            OutlinedButton(
                onClick = onShuffle,
                enabled = totalTracks > 0,
                modifier = Modifier.weight(1f).height(42.dp),
                shape = RoundedCornerShape(21.dp),
                colors = ButtonDefaults.outlinedButtonColors(),
            ) {
                Icon(Icons.Filled.Shuffle, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Shuffle", fontSize = 16.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun PlaylistTrackRow(
    index: Int,
    song: Song,
    dragging: Boolean,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    reorderModifier: Modifier,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Transparent)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 6.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
            if (isCurrent) {
                PlayingVisualizer(isPlaying = isPlaying)
            } else {
                Text(text = (index + 1).toString(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = buildString {
                    append(song.artist)
                    if (song.durationMs > 0L) append(" · ${formatDuration(song.durationMs)}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            IconButton(onClick = { expanded = true }, modifier = reorderModifier) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Track options")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(
                    text = { Text("Remove from playlist") },
                    leadingIcon = { Icon(Icons.Filled.RemoveCircleOutline, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onRemove()
                    },
                )
            }
        }
    }
}

@Composable
private fun PlayingVisualizer(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "playlist visualizer")
    val heights = listOf(0.7f, 1f, 0.55f).mapIndexed { index, restingHeight ->
        transition.animateFloat(
            initialValue = if (isPlaying) 0.25f else restingHeight,
            targetValue = if (isPlaying) restingHeight else restingHeight,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 420 + index * 110),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bar $index",
        )
    }
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier.size(width = 24.dp, height = 22.dp)) {
        val barWidth = 4.dp.toPx()
        val gap = 3.dp.toPx()
        heights.forEachIndexed { index, height ->
            val barHeight = size.height * height.value
            drawRoundRect(
                color = color,
                topLeft = Offset(index * (barWidth + gap), size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f),
            )
        }
    }
}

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
            ),
            libraryTracks = UiState.Content(sampleSongs),
            onNavigateUp = {},
            onSongClick = {},
            onMoveTrack = { _, _ -> },
            onCommitReorder = {},
            onRemoveFromPlaylist = {},
            onAddToPlaylist = {},
            onDeletePlaylist = {},
            onOnlineTrackClick = {},
            playingSongId = 1,
            isPlaying = true,
        )
    }
}

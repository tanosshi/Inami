package com.tanos.inami.feature.library.playlist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.feature.library.browse.EmptyState
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.LoadingState
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Song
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
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    val libraryTracks by libraryViewModel.tracks.collectAsStateWithLifecycle()

    PlaylistBuilderContent(
        detail = detail,
        libraryTracks = libraryTracks,
        onNavigateUp = onNavigateUp,
        onSongClick = onSongClick,
        onMoveTrack = viewModel::moveTrack,
        onCommitReorder = viewModel::commitReorder,
        onRemoveFromPlaylist = { viewModel.removeFromPlaylist(playlistId, it) },
        onAddToPlaylist = { viewModel.addToPlaylist(playlistId, it) },
        modifier = modifier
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
    modifier: Modifier = Modifier,
) {
    var showAddMusic by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        topBar = {
            InamiTopBar(
                title = detail.playlist?.name ?: "Playlist",
                onNavigateUp = onNavigateUp,
                actions = {
                    IconButton(onClick = { showAddMusic = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "Add music")
                    }
                },
            )
        },
    ) { innerPadding ->
        val content = Modifier.padding(innerPadding).fillMaxSize()
        when {
            !detail.loaded -> LoadingState(content)
            detail.tracks.isEmpty() -> EmptyState(
                message = "This playlist is empty",
                hint = "Add tracks from the library to start building.",
                modifier = content,
            )

            else -> ReorderableTrackList(
                tracks = detail.tracks,
                onMove = onMoveTrack,
                onDrop = onCommitReorder,
                onRemove = onRemoveFromPlaylist,
                onSongClick = onSongClick,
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
                                    shape = RoundedCornerShape(6.dp),
                                )
                            },
                            modifier = Modifier.clickable {
                                onAddToPlaylist(listOf(song.id))
                            },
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
}

@Composable
private fun ReorderableTrackList(
    tracks: List<Song>,
    onMove: (Int, Int) -> Unit,
    onDrop: () -> Unit,
    onRemove: (Long) -> Unit,
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reorderState = rememberReorderState(onMove = onMove, onDrop = onDrop)
    LazyColumn(modifier = modifier.fillMaxSize(), state = reorderState.listState) {
        itemsIndexed(tracks, key = { _, song -> song.id }) { index, song ->
            val dragging = reorderState.isDragging(index)
            val yOffset = reorderState.offsetFor(index)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                    .offset { IntOffset(0, yOffset.roundToInt()) }
                    .zIndex(if (dragging) 1f else 0f)
                    .testTag("playlist_track_$index"),
                colors = if (dragging) {
                    CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
                } else {
                    CardDefaults.cardColors()
                },
            ) {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = {
                        Text(text = song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    supportingContent = {
                        Text(text = song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    leadingContent = {
                        ArtworkImage(
                            model = song.artworkUri,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            shape = RoundedCornerShape(8.dp),
                        )
                    },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { onRemove(song.id) }) {
                                Icon(Icons.Filled.RemoveCircleOutline, contentDescription = "Remove from playlist")
                            }
                            Icon(
                                imageVector = Icons.Filled.DragHandle,
                                contentDescription = "Reorder handle",
                                modifier = Modifier
                                    .size(40.dp)
                                    .padding(8.dp)
                                    .reorderHandle(reorderState, index),
                            )
                        }
                    },
                    modifier = Modifier.clickable { onSongClick(song.id) },
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PlaylistBuilderContentPreview() {
    val sampleSongs = listOf(
        Song(1, "Nightcall", "Kavinsky", "OutRun", 257_000, sourceUri = ""),
        Song(2, "Resonance", "Home", "Odyssey", 212_000, sourceUri = "")
    )
    val state = PlaylistDetailState(
        loaded = true,
        playlist = com.tanos.inami.model.Playlist(1, "Synthwave Mix", 0),
        tracks = sampleSongs
    )
    InamiTheme {
        PlaylistBuilderContent(
            detail = state,
            libraryTracks = UiState.Content(sampleSongs),
            onNavigateUp = {},
            onSongClick = {},
            onMoveTrack = { _, _ -> },
            onCommitReorder = {},
            onRemoveFromPlaylist = {},
            onAddToPlaylist = {}
        )
    }
}

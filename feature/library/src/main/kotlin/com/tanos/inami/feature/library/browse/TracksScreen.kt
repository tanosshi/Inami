package com.tanos.inami.feature.library.browse

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.playlist.PlaylistPickerItem
import com.tanos.inami.feature.library.playlist.PlaylistPickerSheet
import com.tanos.inami.feature.library.playlist.SelectionAction
import com.tanos.inami.feature.library.playlist.SelectionActionBar
import com.tanos.inami.model.Song

@Composable
fun TracksScreen(
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenFolderPicker: () -> Unit = {},
    onShuffle: () -> Unit = {},
    miniPlayerActive: Boolean = false,
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbum: (Long) -> Unit = {},
    onOpenProperties: (Long) -> Unit = {},
    selectionController: TrackSelectionController? = null,
    viewModel: LibraryViewModel = hiltViewModel(),
    actionsViewModel: SongActionsViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    val state by viewModel.tracks.collectAsStateWithLifecycle()
    val playlists by actionsViewModel.playlists.collectAsStateWithLifecycle()
    val internalSelection = rememberTrackSelectionController()
    val selection = selectionController ?: internalSelection
    val songs = (state as? UiState.Content)?.data.orEmpty()
    val selectedSongs = songs.filter { it.id in selection.selectedIds }
    var sheetSong by remember { mutableStateOf<Song?>(null) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }

    LaunchedEffect(songs) { selection.syncAvailable(songs.map(Song::id)) }
    BackHandler(enabled = selection.isActive) { selection.clear() }

    TracksContent(
        state = state,
        selectedIds = selection.selectedIds,
        onSongClick = { songId ->
            haptic.microDialPrecision()
            if (selection.isActive) selection.toggle(songId) else onSongClick(songId)
        },
        onSongOptions = {
            haptic.accordionUnfold()
            sheetSong = it
        },
        modifier = modifier,
        contentPadding = contentPadding,
        onOpenFolderPicker = onOpenFolderPicker,
        onShuffle = onShuffle,
        miniPlayerActive = miniPlayerActive,
        selectionActive = selection.isActive,
        selectionActions = {
            SelectionActionBar(
                actions = listOf(
                    SelectionAction("Play", Icons.Filled.PlayArrow) {
                        actionsViewModel.play(selectedSongs)
                        selection.clear()
                    },
                    SelectionAction("Add playlist", Icons.Filled.PlaylistAdd) {
                        showPlaylistPicker = true
                    },
                    SelectionAction("Share", Icons.Filled.Share) {
                        shareSongs(context, selectedSongs)
                        selection.clear()
                    },
                    SelectionAction("Delete", Icons.Filled.DeleteOutline) {
                        showDeleteConfirmation = true
                    },
                ),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = contentPadding.calculateBottomPadding()),
            )
        },
    )

    sheetSong?.let { song ->
        SongActionsSheet(
            song = song,
            onDismiss = { sheetSong = null },
            onOpenArtist = onOpenArtist,
            onOpenAlbum = onOpenAlbum,
            onOpenProperties = onOpenProperties,
            onSelect = { selection.select(song.id) },
            viewModel = actionsViewModel,
        )
    }

    if (showPlaylistPicker) {
        PlaylistPickerSheet(
            items = playlists.map { playlist ->
                PlaylistPickerItem(
                    id = playlist.id.toString(),
                    title = playlist.name,
                    supportingText = "${playlist.trackCount} songs",
                    artworkUri = playlist.customArtworkUri ?: playlist.artworkUris.firstOrNull(),
                )
            },
            onSelect = { item ->
                selection.selectedIds.forEach { songId ->
                    actionsViewModel.addToPlaylist(songId, item.id.toLong())
                }
                showPlaylistPicker = false
                selection.clear()
            },
            onDismiss = { showPlaylistPicker = false },
        )
    }

    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text("Delete selected songs?") },
            text = { Text("The selected songs will be moved to the recycling bin.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        actionsViewModel.recycle(selection.selectedIds)
                        showDeleteConfirmation = false
                        selection.clear()
                    },
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmation = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun TracksContent(
    state: UiState<List<Song>>,
    selectedIds: Set<Long>,
    onSongClick: (Long) -> Unit,
    onSongOptions: (Song) -> Unit = {},
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenFolderPicker: () -> Unit = {},
    onShuffle: () -> Unit = {},
    miniPlayerActive: Boolean = false,
    selectionActive: Boolean = false,
    selectionActions: @Composable BoxScope.() -> Unit = {},
) {
    LibraryStateHost(
        state = state,
        emptyMessage = "No tracks yet",
        emptyHint = "Pick a folder or run a scan to index your music.",
        emptyActionLabel = "Add music folder",
        onEmptyAction = onOpenFolderPicker,
        modifier = modifier,
    ) { songs ->
        Box(Modifier.fillMaxSize()) {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
                items(
                    items = songs,
                    key = Song::id,
                    contentType = { "track" },
                ) { song ->
                    val haptic = LocalHapticController.current
                    SongRow(
                        title = song.title,
                        artist = song.artist,
                        album = song.album,
                        artworkUri = song.artworkUri,
                        onClick = { onSongClick(song.id) },
                        onLongClick = { onSongOptions(song) },
                        selected = song.id in selectedIds,
                        trailing = {
                            IconButton(onClick = {
                                haptic.accordionUnfold()
                                onSongOptions(song)
                            }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Song options")
                            }
                        },
                    )
                }
                if (selectionActive) item { Spacer(Modifier.height(80.dp)) }
            }
            val hapticFab = LocalHapticController.current
            FloatingActionButton(
                onClick = {
                    if (!selectionActive) {
                        hapticFab.successPulse()
                        onShuffle()
                    }
                },
                containerColor = if (selectionActive) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
                contentColor = if (selectionActive) {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = if (miniPlayerActive) 88.dp else 20.dp),
            ) {
                Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle all tracks")
            }
            if (selectionActive) selectionActions()
        }
    }
}

private fun shareSongs(context: Context, songs: List<Song>) {
    if (songs.isEmpty()) return
    runCatching {
        val uris = ArrayList(songs.map { Uri.parse(it.sourceUri) })
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "audio/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share songs"))
    }
}

@Preview
@Composable
private fun TracksContentPreview() {
    InamiTheme {
        TracksContent(
            state = UiState.Content(
                listOf(Song(1, "Track", "Artist", "Album", 180_000, sourceUri = "content://track")),
            ),
            selectedIds = setOf(1),
            onSongClick = {},
            selectionActive = true,
        )
    }
}

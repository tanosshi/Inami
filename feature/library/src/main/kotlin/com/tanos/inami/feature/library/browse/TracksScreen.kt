package com.tanos.inami.feature.library.browse

import com.tanos.inami.designsystem.artwork.coverModel

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.tanos.inami.designsystem.LocalHapticController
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
    val tracks = viewModel.pagedTracks.collectAsLazyPagingItems()
    val sortFilter by viewModel.sortFilterState.collectAsStateWithLifecycle()
    val currentSongId by actionsViewModel.currentSongId.collectAsStateWithLifecycle()
    val playlists by actionsViewModel.playlists.collectAsStateWithLifecycle()
    val internalSelection = rememberTrackSelectionController()
    val selection = selectionController ?: internalSelection
    var sheetSongId by remember { mutableStateOf<Long?>(null) }
    var sheetSong by remember { mutableStateOf<Song?>(null) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }

    LaunchedEffect(sheetSongId) {
        val songId = sheetSongId
        sheetSong = if (songId == null) null else viewModel.getSong(songId)
    }
    BackHandler(enabled = selection.isActive) { selection.clear() }
    LaunchedEffect(selection.isActive) {
        viewModel.setTrackListFrozen(selection.isActive)
        if (selection.isActive) selection.syncAvailable(viewModel.visibleTrackIds())
    }
    DisposableEffect(viewModel) { onDispose { viewModel.setTrackListFrozen(false) } }

    PagedTracksContent(
        songs = tracks,
        sortField = sortFilter.field,
        sortKey = sortFilter,
        selectedIds = selection.selectedIds,
        currentSongId = currentSongId,
        onSongClick = { songId ->
            haptic.microDialPrecision()
            if (selection.isActive) selection.toggle(songId) else onSongClick(songId)
        },
        onSongOptions = { songId ->
            haptic.accordionUnfold()
            sheetSongId = songId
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
                        actionsViewModel.play(selection.selectedIds.toList()) { selection.clear() }
                    },
                    SelectionAction("Add playlist", Icons.Filled.PlaylistAdd) {
                        showPlaylistPicker = true
                    },
                    SelectionAction("Share", Icons.Filled.Share) {
                        actionsViewModel.loadSongs(selection.selectedIds.toList()) { selectedSongs ->
                            shareSongs(context, selectedSongs)
                            selection.clear()
                        }
                    },
                    SelectionAction("Delete", Icons.Filled.DeleteOutline) {
                        showDeleteConfirmation = true
                    },
                ),
                selectedCount = selection.selectedIds.size,
                onClear = selection::clear,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = contentPadding.calculateBottomPadding()),
            )
        },
    )

    sheetSong?.let { song ->
        SongActionsSheet(
            song = song,
            onDismiss = { sheetSongId = null },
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
                    artworkUri = playlist.coverModel,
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
            text = { Text(com.tanos.inami.app.deleteOutcomeText(selection.selectedIds.size, com.tanos.inami.app.LocalRecycleBinEnabled.current)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        actionsViewModel.recycle(selection.selectedIds)
                        showDeleteConfirmation = false
                        selection.clear()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmation = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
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

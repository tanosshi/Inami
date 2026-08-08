package com.tanos.inami.feature.library.browse

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MoreHoriz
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.model.mapContent
import com.tanos.inami.feature.library.playlist.PlaylistPickerItem
import com.tanos.inami.feature.library.playlist.PlaylistPickerSheet
import com.tanos.inami.feature.library.playlist.SelectionAction
import com.tanos.inami.feature.library.playlist.SelectionActionBar
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongPlayCount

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
    val fullState by viewModel.tracks.collectAsStateWithLifecycle()
    val sortFilter by viewModel.sortFilterState.collectAsStateWithLifecycle()
    val playStats by viewModel.songPlayStats.collectAsStateWithLifecycle()
    val playStatsBySong = remember(playStats) { playStats.associateBy(SongPlayCount::songId) }
    val visibleTrackIds by viewModel.visibleTrackIds.collectAsStateWithLifecycle()
    val playlists by actionsViewModel.playlists.collectAsStateWithLifecycle()
    val internalSelection = rememberTrackSelectionController()
    val selection = selectionController ?: internalSelection
    var sheetSongId by remember { mutableStateOf<Long?>(null) }
    var sheetSong by remember { mutableStateOf<Song?>(null) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }

    LaunchedEffect(visibleTrackIds) { selection.syncAvailable(visibleTrackIds) }
    LaunchedEffect(sheetSongId) {
        val songId = sheetSongId
        sheetSong = if (songId == null) null else viewModel.getSong(songId)
    }
    BackHandler(enabled = selection.isActive) { selection.clear() }

    TracksContent(
        state = fullState,
        sortField = sortFilter.field,
        playStatsBySong = playStatsBySong,
        selectedIds = selection.selectedIds,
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
    sortField: LibrarySortField,
    playStatsBySong: Map<Long, SongPlayCount>,
    selectedIds: Set<Long>,
    onSongClick: (Long) -> Unit,
    onSongOptions: (Long) -> Unit = {},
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
        val listState = rememberLazyListState()
        val locale = LocalConfiguration.current.locales[0]
        var isFastScrollbarDragging by remember { mutableStateOf(false) }

        Box(Modifier.fillMaxSize()) {
            InamiFastScrollbar(
                listState = listState,
                items = songs,
                itemKey = Song::id,
                labelForItem = { song, index, totalCount ->
                    trackFastScrollLabel(
                        song = song,
                        field = sortField,
                        index = index,
                        totalCount = totalCount,
                        playStats = playStatsBySong[song.id],
                        locale = locale,
                    )
                },
                onDraggingChanged = { isFastScrollbarDragging = it },
                contentPadding = contentPadding,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = contentPadding,
            ) {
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
                        onLongClick = { onSongOptions(song.id) },
                        selected = song.id in selectedIds,
                        trailing = {
                            IconButton(onClick = {
                                haptic.accordionUnfold()
                                onSongOptions(song.id)
                            }) {
                                Icon(Icons.Filled.MoreHoriz, contentDescription = "Song options")
                            }
                        },
                    )
                }
                if (selectionActive) item { Spacer(Modifier.height(80.dp)) }
            }
            }
            AnimatedVisibility(
                visible = !isFastScrollbarDragging,
                enter = fadeIn(tween(190)) + scaleIn(tween(190), initialScale = 0.92f),
                exit = fadeOut(tween(130)) + scaleOut(tween(130), targetScale = 0.92f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = if (miniPlayerActive) 92.dp else 20.dp),
            ) {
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
                ) {
                    Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle all tracks")
                }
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
                listOf(
                    Song(
                        id = 1,
                        title = "Track",
                        artist = "Artist",
                        album = "Album",
                        durationMs = 180_000,
                        artworkUri = null,
                        sourceUri = "file:///track.mp3",
                    ),
                ),
            ),
            sortField = LibrarySortField.TITLE,
            playStatsBySong = emptyMap(),
            selectedIds = setOf(1),
            onSongClick = {},
            selectionActive = true,
        )
    }
}

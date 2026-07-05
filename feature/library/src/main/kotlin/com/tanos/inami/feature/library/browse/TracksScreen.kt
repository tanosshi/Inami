package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Song

import com.tanos.inami.designsystem.LocalHapticController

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
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    val state by viewModel.tracks.collectAsStateWithLifecycle()
    var sheetSong by remember { mutableStateOf<Song?>(null) }
    TracksContent(
        state = state,
        onSongClick = { 
            haptic.microDialPrecision()
            onSongClick(it) 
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
    )
    sheetSong?.let { song ->
        SongActionsSheet(
            song = song,
            onDismiss = { sheetSong = null },
            onOpenArtist = onOpenArtist,
            onOpenAlbum = onOpenAlbum,
            onOpenProperties = onOpenProperties,
        )
    }
}

@Composable
private fun TracksContent(
    state: UiState<List<Song>>,
    onSongClick: (Long) -> Unit,
    onSongOptions: (Song) -> Unit = {},
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenFolderPicker: () -> Unit = {},
    onShuffle: () -> Unit = {},
    miniPlayerActive: Boolean = false,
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
                    key = { it.id },
                    contentType = { "track" },
                ) { song ->
                        val haptic = LocalHapticController.current
                        val hapticRef = haptic
                        SongRow(
                            title = song.title,
                            artist = song.artist,
                            album = song.album,
                            artworkUri = song.artworkUri,
                            onClick = { onSongClick(song.id) },
                            onLongClick = { onSongOptions(song) },
                            trailing = {
                                IconButton(onClick = {
                                    hapticRef.accordionUnfold()
                                    onSongOptions(song)
                                }) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "Song options")
                                }
                            },
                        )
                }
            }
            val hapticFab = LocalHapticController.current
            FloatingActionButton(
                onClick = {
                    hapticFab.successPulse()
                    onShuffle()
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = if (miniPlayerActive) 88.dp else 20.dp),
            ) {
                Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle all tracks")
            }
        }
    }
}

@Preview
@Composable
private fun TracksContentPreview() {
    InamiTheme {
        TracksContent(
            state = UiState.Content(
                listOf(
                    Song(1, "Nightcall", "Kavinsky", "OutRun", 257_000, sourceUri = "content://1"),
                    Song(2, "Resonance", "Home", "Odyssey", 212_000, sourceUri = "content://2"),
                ),
            ),
            onSongClick = {},
        )
    }
}

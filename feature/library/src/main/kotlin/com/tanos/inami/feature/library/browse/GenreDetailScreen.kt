package com.tanos.inami.feature.library.browse

import com.tanos.inami.common.userMessage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.model.toUiState
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GenreDetailViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
) : ViewModel() {
    private val genreId = MutableStateFlow<Long?>(null)

    fun setGenre(id: Long) {
        genreId.value = id
    }

    val tracks: StateFlow<UiState<List<Song>>> =
        genreId.filterNotNull()
            .flatMapLatest { musicRepository.observeGenreTracks(it) }
            .map { it.toUiState() }
            .catch { emit(UiState.Error(it.userMessage ?: "Failed to load genre")) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)
}

@Composable
fun GenreDetailScreen(
    genreId: Long,
    genreName: String,
    onNavigateUp: () -> Unit,
    onSongClick: (Long) -> Unit,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: GenreDetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(genreId) { viewModel.setGenre(genreId) }
    val state by viewModel.tracks.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = genreName, onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        LibraryStateHost(
            state = state,
            emptyMessage = "No tracks in this genre",
            emptyHint = "Tracks appear here once tagged with this genre.",
            modifier = Modifier.padding(innerPadding).fillMaxSize(),
        ) { songs ->
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
                item {
                    val haptic = LocalHapticController.current
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(onClick = {
                            haptic.successPulse()
                            onPlayAll()
                        }, modifier = Modifier.weight(1f),
                            shapes = ButtonDefaults.shapes(),) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Text("Play all", modifier = Modifier.padding(start = 8.dp))
                        }
                        OutlinedButton(onClick = {
                            haptic.successPulse()
                            onShuffle()
                        }, modifier = Modifier.weight(1f),
                            shapes = ButtonDefaults.shapes(),) {
                            Icon(Icons.Filled.Shuffle, contentDescription = null)
                            Text("Shuffle", modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
                items(songs, key = { it.id }) { song ->
                    SongRow(
                        title = song.title,
                        artist = song.artist,
                        album = song.album,
                        artworkUri = song.artworkUri,
                        onClick = { onSongClick(song.id) },
                    )
                }
            }
        }
    }
}

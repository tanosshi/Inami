package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@Composable
fun FavouritesScreen(
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    favouritesViewModel: FavouritesViewModel = hiltViewModel(),
) {
    val tracks by libraryViewModel.tracks.collectAsStateWithLifecycle()
    val favoriteIds by favouritesViewModel.favoriteIds.collectAsStateWithLifecycle()

    val state = when (val t = tracks) {
        is UiState.Content -> {
            val favourites = remember(t.data, favoriteIds) {
                t.data.filter { it.id in favoriteIds }
            }
            if (favourites.isEmpty()) UiState.Empty else UiState.Content(favourites)
        }
        else -> t
    }

    FavouritesContent(
        state = state,
        onSongClick = onSongClick,
        modifier = modifier,
        contentPadding = contentPadding
    )
}

@Composable
private fun FavouritesContent(
    state: UiState<List<Song>>,
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LibraryStateHost(
        state = state,
        emptyMessage = "No favourites yet",
        emptyHint = "Tap the heart on a song to collect it here.",
        modifier = modifier,
    ) { songs ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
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

@HiltViewModel
class FavouritesViewModel @Inject constructor(
    favoritesRepository: FavoritesRepository,
) : ViewModel() {
    val favoriteIds: StateFlow<Set<Long>> =
        favoritesRepository.observeFavorites()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptySet(),
            )
}

@Preview(showBackground = true)
@Composable
private fun FavouritesContentPreview() {
    val sampleSongs = listOf(
        Song(1, "Resonance", "Home", "Odyssey", 212_000, sourceUri = "content://1", source = SongSource.LOCAL),
        Song(2, "Nightcall", "Kavinsky", "OutRun", 257_000, sourceUri = "content://2", source = SongSource.LOCAL)
    )
    InamiTheme {
        FavouritesContent(
            state = UiState.Content(sampleSongs),
            onSongClick = {}
        )
    }
}

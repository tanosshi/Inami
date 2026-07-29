package com.tanos.inami.feature.library.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.feature.library.browse.LibraryStateHost
import com.tanos.inami.feature.library.browse.SongRow
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.model.toUiState
import com.tanos.inami.model.SongListItem
import com.tanos.inami.model.SortOrder
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class MostPlayedSongsViewModel @Inject constructor(
    musicRepository: MusicRepository,
    playStatsRepository: PlayStatsRepository,
) : ViewModel() {

    val songs: StateFlow<UiState<List<SongListItem>>> = combine(
        musicRepository.observeSongWindow(
            sortOrder = SortOrder.PLAY_COUNT_DESC,
            limit = Int.MAX_VALUE,
        ),
        playStatsRepository.observeTopSongs(Int.MAX_VALUE),
    ) { sortedSongs, playedSongs ->
        filterMostPlayedSongs(
            songs = sortedSongs,
            playedIds = playedSongs.mapTo(mutableSetOf()) { it.songId },
        )
    }
        .map { songs -> songs.toUiState() }
        .catch { emit(UiState.Error("Couldn’t load most played songs")) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UiState.Loading,
        )
}

internal fun filterMostPlayedSongs(
    songs: List<SongListItem>,
    playedIds: Set<Long>,
): List<SongListItem> = songs.filter { it.id in playedIds }

@Composable
fun MostPlayedScreen(
    onNavigateUp: () -> Unit,
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: MostPlayedSongsViewModel = hiltViewModel(),
) {
    val state by viewModel.songs.collectAsStateWithLifecycle()
    MostPlayedContent(
        state = state,
        onNavigateUp = onNavigateUp,
        onSongClick = onSongClick,
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

@Composable
private fun MostPlayedContent(
    state: UiState<List<SongListItem>>,
    onNavigateUp: () -> Unit,
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    Scaffold(
        modifier = modifier
            .padding(contentPadding)
            .consumeWindowInsets(contentPadding),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            InamiTopBar(
                title = "Most played",
                onNavigateUp = onNavigateUp,
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LibraryStateHost(
                state = state,
                emptyMessage = "No most played songs",
                emptyHint = "Songs appear here after you play them.",
                modifier = Modifier.fillMaxSize(),
            ) { songs ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                ) {
                    items(
                        items = songs,
                        key = SongListItem::id,
                    ) { song ->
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
}

private val previewSongs = listOf(
    SongListItem(
        id = 1,
        title = "Moonlight Sunrise",
        artist = "TWICE",
        album = "Ready to Be",
        durationMs = 181_000,
        artworkUri = null,
    ),
    SongListItem(
        id = 2,
        title = "Ditto",
        artist = "NewJeans",
        album = "OMG",
        durationMs = 186_000,
        artworkUri = null,
    ),
)

@Preview(name = "Most played light", showBackground = true, widthDp = 412, heightDp = 892)
@Composable
private fun MostPlayedLightPreview() {
    InamiTheme(darkTheme = false, dynamicColor = false) {
        MostPlayedContent(
            state = UiState.Content(previewSongs),
            onNavigateUp = {},
            onSongClick = {},
        )
    }
}

@Preview(name = "Most played dark", showBackground = true, widthDp = 412, heightDp = 892)
@Composable
private fun MostPlayedDarkPreview() {
    InamiTheme(darkTheme = true, dynamicColor = false) {
        MostPlayedContent(
            state = UiState.Content(previewSongs),
            onNavigateUp = {},
            onSongClick = {},
        )
    }
}

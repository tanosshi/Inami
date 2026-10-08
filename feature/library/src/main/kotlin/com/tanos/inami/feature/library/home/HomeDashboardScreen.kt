package com.tanos.inami.feature.library.home

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun HomeDashboardScreen(
    onSongClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onOpenRecentlyAdded: () -> Unit,
    onOpenRecentlyPlayed: () -> Unit,
    onOpenMostPlayed: () -> Unit,
    onOpenFavourites: () -> Unit,
    onGenreClick: (Long, String) -> Unit,
    onOpenGenres: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenArtistByName: (String) -> Unit = {},
    onConnectLastFm: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
    lastFmViewModel: LastFmHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lastFmState by lastFmViewModel.uiState.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val currentOnSongClick by androidx.compose.runtime.rememberUpdatedState(onSongClick)
    androidx.compose.runtime.LaunchedEffect(lastFmViewModel) {
        lastFmViewModel.eventFlow.collect { event ->
            when (event) {
                is LastFmHomeEvent.PlayLocal -> currentOnSongClick(event.songId)
                is LastFmHomeEvent.Message -> android.widget.Toast.makeText(context, event.text, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    val lastFmActions = androidx.compose.runtime.remember(lastFmViewModel, onOpenArtistByName, onConnectLastFm) {
        LastFmHomeActions(
            onPlay = lastFmViewModel::play,
            onOpenArtist = onOpenArtistByName,
            onRefresh = lastFmViewModel::refresh,
            onRetrySending = lastFmViewModel::retrySending,
            onConnect = onConnectLastFm,
        )
    }
    HomeDashboardContent(
        state = HomeDashboardState(
            recentSongs = state.recentSongs,
            suggestions = state.suggestions,
            topArtists = state.topArtists.map { HomeDashboardArtist(it.id, it.name, it.artworkUri, it.playCount) },
            genreTags = state.genreTags,
            isRefreshing = state.isRefreshing,
            isLoaded = state.isLoaded,
        ),
        onSongClick = onSongClick,
        onArtistClick = onArtistClick,
        onOpenRecentlyAdded = onOpenRecentlyAdded,
        onOpenRecentlyPlayed = onOpenRecentlyPlayed,
        onOpenMostPlayed = onOpenMostPlayed,
        onOpenFavourites = onOpenFavourites,
        onGenreClick = onGenreClick,
        onOpenGenres = onOpenGenres,
        onRefresh = {
            viewModel.refresh()
            lastFmViewModel.refresh()
        },
        modifier = modifier,
        contentPadding = contentPadding,
        lastFm = lastFmState,
        lastFmActions = lastFmActions,
    )
}

internal data class SuggestionMosaicLayout(val visibleCount: Int, val compactCount: Int, val bottomCount: Int)

internal fun suggestionMosaicLayout(itemCount: Int): SuggestionMosaicLayout {
    val count = itemCount.coerceIn(0, 9)
    return if (count < 4) SuggestionMosaicLayout(count, count, 0) else SuggestionMosaicLayout(count, 0, count - 4)
}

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
    onOpenTracks: () -> Unit,
    onOpenRecentlyPlayed: () -> Unit,
    onOpenMostPlayed: () -> Unit,
    onOpenFavourites: () -> Unit,
    onGenreClick: (Long, String) -> Unit,
    onOpenGenres: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HomeDashboardContent(
        state = HomeDashboardState(
            recentSongs = state.recentSongs,
            suggestions = state.suggestions,
            topArtists = state.topArtists.map { HomeDashboardArtist(it.id, it.name, it.artworkUri, it.playCount) },
            genres = state.genreTags.map { HomeDashboardGenre(it.genreId, it.name, it.playCount, it.trackCount) },
            isRefreshing = state.isRefreshing,
        ),
        onSongClick = onSongClick,
        onArtistClick = onArtistClick,
        onOpenTracks = onOpenTracks,
        onOpenRecentlyPlayed = onOpenRecentlyPlayed,
        onOpenMostPlayed = onOpenMostPlayed,
        onOpenFavourites = onOpenFavourites,
        onGenreClick = onGenreClick,
        onOpenGenres = onOpenGenres,
        onRefresh = viewModel::refresh,
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

internal data class SuggestionMosaicLayout(val visibleCount: Int, val compactCount: Int, val bottomCount: Int)

internal fun suggestionMosaicLayout(itemCount: Int): SuggestionMosaicLayout {
    val count = itemCount.coerceIn(0, 9)
    return if (count < 4) SuggestionMosaicLayout(count, count, 0) else SuggestionMosaicLayout(count, 0, count - 4)
}

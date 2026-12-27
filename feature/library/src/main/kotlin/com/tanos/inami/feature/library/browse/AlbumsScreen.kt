package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.library.model.mapContent
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Album
import com.tanos.inami.model.CollectionLayout

@Composable
fun AlbumsScreen(
    onAlbumClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: LibraryViewModel = hiltViewModel(),
    favouritesViewModel: FavouritesViewModel = hiltViewModel(),
) {
    val rawState by viewModel.albums.collectAsStateWithLifecycle()
    val sortFilter by viewModel.sortFilterState.collectAsStateWithLifecycle()
    val favoriteIds by favouritesViewModel.favoriteAlbumIds.collectAsStateWithLifecycle()
    val display by viewModel.libraryDisplay.collectAsStateWithLifecycle()
    var selectedAlbum by remember { mutableStateOf<Album?>(null) }
    val likedOnly = LibraryFilterOption.LIKED in sortFilter.filters
    val state = remember(rawState, likedOnly, favoriteIds) {
        rawState.mapContent { albums -> if (likedOnly) albums.filter { it.id in favoriteIds } else albums }
    }
    val nothingShown = state is UiState.Empty || (state as? UiState.Content)?.data?.isEmpty() == true
    if (sortFilter.hasFilter && nothingShown) {
        EmptyState(
            message = "Nothing matches these filters",
            hint = "Your albums are still here.",
            actionLabel = "Clear filters",
            onAction = { viewModel.applySortFilter(sortFilter.withoutFilters()) },
            modifier = modifier,
        )
        return
    }
    InamiAlbumsContent(
        state = state,
        onAlbumClick = onAlbumClick,
        onAlbumLongClick = { selectedAlbum = it },
        sortField = sortFilter.field,
        sortKey = sortFilter,
        layout = display?.albumsLayout ?: CollectionLayout.GRID,
        modifier = modifier,
        contentPadding = contentPadding,
    )
    selectedAlbum?.let { album ->
        AlbumActionsSheet(album = album, onDismiss = { selectedAlbum = null })
    }
}

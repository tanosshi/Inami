package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.model.mapContent
import com.tanos.inami.model.Album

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
    var selectedAlbum by remember { mutableStateOf<Album?>(null) }
    val state = rawState.mapContent { albums ->
        if (LibraryFilterOption.LIKED in sortFilter.filters) {
            albums.filter { it.id in favoriteIds }
        } else {
            albums
        }
    }
    AlbumsContent(
        state = state,
        sortField = LibrarySortField.TITLE,
        onAlbumClick = onAlbumClick,
        onAlbumLongClick = { selectedAlbum = it },
        modifier = modifier,
        contentPadding = contentPadding,
    )
    selectedAlbum?.let { album ->
        AlbumActionsSheet(
            album = album,
            onDismiss = { selectedAlbum = null },
        )
    }
}

@Composable
private fun AlbumsContent(
    state: UiState<List<Album>>,
    sortField: LibrarySortField,
    onAlbumClick: (Long) -> Unit,
    onAlbumLongClick: (Album) -> Unit = {},
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LibraryStateHost(
        state = state,
        emptyMessage = "No albums yet",
        modifier = modifier,
    ) { albums ->
        val gridState = rememberLazyGridState()
        val locale = LocalConfiguration.current.locales[0]
        val gridPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 12.dp,
        )
        Box(Modifier.fillMaxSize()) {
            InamiFastGridScrollbar(
                gridState = gridState,
                items = albums,
                itemKey = Album::id,
                labelForItem = { album, index, totalCount ->
                    albumFastScrollLabel(album, sortField, index, totalCount, locale)
                },
                contentPadding = gridPadding,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 140.dp),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = gridPadding,
            ) {
                items(albums, key = { it.id }) { album ->
                    AlbumTile(
                        album = album,
                        onClick = { onAlbumClick(album.id) },
                        onLongClick = { onAlbumLongClick(album) },
                        modifier = Modifier.padding(4.dp),
                    )
                }
            }
            }
        }
    }
}

@Composable
fun AlbumTile(
    album: Album,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    subtitle: String = album.artistName,
) {
    val haptic = LocalHapticController.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(shape)
            .combinedClickable(
                onClick = {
                    haptic.microDialPrecision()
                    onClick()
                },
                onLongClick = {
                    haptic.screenTransition()
                    onLongClick()
                },
            ),
    ) {
        ArtworkImage(
            model = album.artworkUri,
            contentDescription = album.name,
            contentScale = ContentScale.Crop,
            shape = shape,
            modifier = Modifier.fillMaxSize(),
            crossfade = false,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)),
                    ),
                )
                .padding(horizontal = 10.dp, vertical = 9.dp),
        ) {
            androidx.compose.foundation.layout.Column {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = album.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Preview
@Composable
private fun AlbumsContentPreview() {
    InamiTheme {
        AlbumsContent(
            state = UiState.Content(
                listOf(
                    Album(1, "OutRun", 1, "Kavinsky", 2013, null, 13),
                    Album(2, "Odyssey", 2, "Home", 2014, null, 10),
                ),
            ),
            sortField = LibrarySortField.TITLE,
            onAlbumClick = {},
        )
    }
}

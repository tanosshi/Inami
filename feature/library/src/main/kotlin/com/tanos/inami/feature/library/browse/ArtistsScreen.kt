package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Artist

@Composable
fun ArtistsScreen(
    onArtistClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.artists.collectAsStateWithLifecycle()
    ArtistsContent(
        state = state,
        sortField = LibrarySortField.TITLE,
        onArtistClick = onArtistClick,
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

@Composable
private fun ArtistsContent(
    state: UiState<List<Artist>>,
    sortField: LibrarySortField,
    onArtistClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LibraryStateHost(
        state = state,
        emptyMessage = "No artists yet",
        modifier = modifier,
    ) { artists ->
        val listState = rememberLazyListState()
        val locale = LocalConfiguration.current.locales[0]
        Box(Modifier.fillMaxSize()) {
            InamiFastScrollbar(
                listState = listState,
                items = artists,
                itemKey = Artist::id,
                labelForItem = { artist, index, totalCount ->
                    artistFastScrollLabel(artist, sortField, index, totalCount, locale)
                },
                contentPadding = contentPadding,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
            ) {
                items(artists, key = { it.id }) { artist ->
                    val haptic = LocalHapticController.current
                    IconRow(
                        title = artist.name,
                        subtitle = artistSubtitle(artist),
                        modifier = Modifier.clickable {
                                haptic.microDialPrecision()
                                onArtistClick(artist.id)
                            },
                        leadingIcon = {
                            ArtworkImage(
                                model = artist.imageUri,
                                contentDescription = null,
                                shape = CircleShape,
                                modifier = Modifier.size(48.dp),
                                crossfade = false,
                                fallbackIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Person,
                                        contentDescription = null,
                                        modifier = Modifier.size(48.dp),
                                    )
                                },
                            )
                        },
                    )
                }
            }
            }
        }
    }
}

private fun artistSubtitle(artist: Artist): String {
    val albums = "${artist.albumCount} ${if (artist.albumCount == 1) "album" else "albums"}"
    val tracks = "${artist.trackCount} ${if (artist.trackCount == 1) "track" else "tracks"}"
    return "$albums • $tracks"
}

@Preview
@Composable
private fun ArtistsContentPreview() {
    InamiTheme {
        ArtistsContent(
            state = UiState.Content(
                listOf(
                    Artist(1, "Kavinsky", albumCount = 2, trackCount = 18),
                    Artist(2, "Home", albumCount = 3, trackCount = 24),
                ),
            ),
            sortField = LibrarySortField.TITLE,
            onArtistClick = {},
        )
    }
}

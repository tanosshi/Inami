package com.tanos.inami.feature.library.browse

import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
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
    ArtistsContent(state = state, onArtistClick = onArtistClick, modifier = modifier, contentPadding = contentPadding)
}

@Composable
private fun ArtistsContent(
    state: UiState<List<Artist>>,
    onArtistClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LibraryStateHost(
        state = state,
        emptyMessage = "No artists yet",
        modifier = modifier,
    ) { artists ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
            items(artists, key = { it.id }) { artist ->
                val haptic = LocalHapticController.current
                LaunchedEffect(Unit) { haptic.infiniteScrollTick() }
                IconRow(
                    title = artist.name,
                    subtitle = artistSubtitle(artist),
                    modifier = Modifier
                        .animateItem(
                            fadeInSpec = tween(durationMillis = 140, delayMillis = 30),
                            placementSpec = tween(durationMillis = 180),
                            fadeOutSpec = tween(durationMillis = 90),
                        )
                        .clickable {
                            haptic.microDialPrecision()
                            onArtistClick(artist.id)
                        },
                    leadingIcon = {
                        ArtworkImage(
                            model = artist.imageUri,
                            contentDescription = null,
                            shape = CircleShape,
                            modifier = Modifier.size(48.dp),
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
            onArtistClick = {},
        )
    }
}

package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Label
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
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Genre

@Composable
fun GenresScreen(
    onGenreClick: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.genres.collectAsStateWithLifecycle()
    GenresContent(state = state, onGenreClick = onGenreClick, modifier = modifier, contentPadding = contentPadding)
}

@Composable
private fun GenresContent(
    state: UiState<List<Genre>>,
    onGenreClick: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LibraryStateHost(
        state = state,
        emptyMessage = "No genres yet",
        emptyHint = "Genres are filled in as tracks are enriched.",
        modifier = modifier,
    ) { genres ->
        val listState = rememberLazyListState()
        val locale = LocalConfiguration.current.locales[0]
        Box(Modifier.fillMaxSize()) {
            InamiFastScrollbar(
                listState = listState,
                items = genres,
                itemKey = Genre::id,
                labelForItem = { genre, index, totalCount ->
                    genreFastScrollLabel(genre, index, totalCount, shuffled = false, locale = locale)
                },
                contentPadding = contentPadding,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .scrollTopFade(listState, contentPadding.calculateTopPadding()),
                contentPadding = contentPadding,
            ) {
                items(genres, key = { it.id }) { genre ->
                    val haptic = LocalHapticController.current
                    IconRow(
                        title = genre.name,
                        subtitle = "${genre.trackCount} ${if (genre.trackCount == 1) "track" else "tracks"}",
                        modifier = Modifier.clickable {
                            haptic.microDialPrecision()
                            onGenreClick(genre.id, genre.name)
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Label,
                                contentDescription = null,
                                modifier = Modifier.size(40.dp),
                            )
                        },
                    )
                }
            }
            }
        }
    }
}

@Preview
@Composable
private fun GenresContentPreview() {
    InamiTheme {
        GenresContent(
            state = UiState.Content(
                listOf(Genre(1, "Synthwave", 42), Genre(2, "Indie", 17)),
            ),
            onGenreClick = { _, _ -> },
        )
    }
}

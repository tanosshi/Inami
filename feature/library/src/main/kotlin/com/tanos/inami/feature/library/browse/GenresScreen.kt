package com.tanos.inami.feature.library.browse

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Genre

@Composable
fun GenresScreen(
    onGenreClick: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: GenresViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    GenresContent(state = state, onGenreClick = onGenreClick, modifier = modifier, contentPadding = contentPadding)
}

@Immutable
private sealed interface GenreGridEntry {
    val key: String

    data class Header(val title: String, val subtitle: String?) : GenreGridEntry {
        override val key: String get() = "header:$title"
    }

    data class Item(val genre: Genre, val onLastFm: Boolean) : GenreGridEntry {
        override val key: String get() = "genre:${genre.id}"
    }
}

private fun GenresUiState.toEntries(): List<GenreGridEntry> = buildList {
    val sectioned = lastFm.isNotEmpty()
    if (sectioned && library.isNotEmpty()) add(GenreGridEntry.Header("In your library", null))
    library.forEach { add(GenreGridEntry.Item(it, onLastFm = false)) }
    if (sectioned) {
        add(GenreGridEntry.Header("From your Last.fm", "Genres you listen to that aren't in your library yet"))
        lastFm.forEach { add(GenreGridEntry.Item(it, onLastFm = true)) }
    }
}

@Composable
private fun GenresContent(
    state: UiState<GenresUiState>,
    onGenreClick: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LibraryStateHost(
        state = state,
        emptyMessage = "No genres yet",
        emptyHint = "Genres are filled in as tracks are enriched, or come from your Last.fm once connected.",
        modifier = modifier,
    ) { genres ->
        val entries = remember(genres) { genres.toEntries() }
        val gridState = rememberLazyGridState()
        val locale = LocalConfiguration.current.locales[0]
        val gridPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        )
        InamiFastGridScrollbar(
            gridState = gridState,
            items = entries,
            itemKey = GenreGridEntry::key,
            labelForItem = { entry, index, totalCount ->
                when (entry) {
                    is GenreGridEntry.Header -> entry.title
                    is GenreGridEntry.Item -> genreFastScrollLabel(entry.genre, index, totalCount, shuffled = false, locale = locale)
                }
            },
            contentPadding = gridPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                state = gridState,
                modifier = Modifier
                    .fillMaxSize()
                    .scrollTopFade(gridState, contentPadding.calculateTopPadding()),
                contentPadding = gridPadding,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    items = entries,
                    key = GenreGridEntry::key,
                    span = { entry -> GridItemSpan(if (entry is GenreGridEntry.Header) maxLineSpan else 1) },
                    contentType = { it::class },
                ) { entry ->
                    when (entry) {
                        is GenreGridEntry.Header -> GenreSectionHeader(entry, Modifier.animateItem())
                        is GenreGridEntry.Item -> GenreCard(
                            genre = entry.genre,
                            onLastFm = entry.onLastFm,
                            onClick = { onGenreClick(entry.genre.id, entry.genre.name) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GenreSectionHeader(header: GenreGridEntry.Header, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
        Text(
            header.title,
            style = MaterialTheme.typography.titleMediumEmphasized,
            modifier = Modifier.semantics { heading() },
        )
        header.subtitle?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GenreCard(
    genre: Genre,
    onLastFm: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val tone = genreTone(genre.name, MaterialTheme.colorScheme)
    val icon = remember(genre.name) { genreIcon(genre.name) }
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        color = tone.container,
        contentColor = tone.content,
        shape = GenreCardShape,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(GenreCardAspect)
            .pressScale(interactionSource, pressedScale = 0.96f),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button,
                ) {
                    haptic.microDialPrecision()
                    onClick()
                }
                .padding(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(tone.content.copy(alpha = 0.12f), MaterialShapes.Cookie9Sided.toShape()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(26.dp))
            }
            Column(Modifier.align(Alignment.BottomStart)) {
                Text(
                    genre.name,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.size(2.dp))
                if (onLastFm) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Rounded.Cloud, contentDescription = null, modifier = Modifier.size(14.dp))
                        Text("On Last.fm", style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    Text(
                        "${genre.trackCount} ${if (genre.trackCount == 1) "track" else "tracks"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = tone.content.copy(alpha = 0.78f),
                    )
                }
            }
        }
    }
}

private val GenreCardShape = RoundedCornerShape(28.dp)
private const val GenreCardAspect = 1.25f

@Preview
@Composable
private fun GenresContentPreview() {
    InamiTheme {
        GenresContent(
            state = UiState.Content(
                GenresUiState(
                    library = listOf(Genre(1, "Synthwave", 42), Genre(2, "Indie Rock", 17), Genre(3, "Hip-Hop", 8)),
                    lastFm = listOf(Genre(-4, "Shoegaze"), Genre(-5, "Jazz")),
                ),
            ),
            onGenreClick = { _, _ -> },
        )
    }
}

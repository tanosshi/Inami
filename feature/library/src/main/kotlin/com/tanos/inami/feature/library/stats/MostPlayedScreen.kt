package com.tanos.inami.feature.library.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.tooling.preview.Preview
import com.tanos.inami.common.countOf
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.feature.library.browse.EmptyState
import com.tanos.inami.model.ArtistPlayCount
import com.tanos.inami.model.GenrePlayCount
import com.tanos.inami.model.SongPlayCount
import com.tanos.inami.designsystem.LocalHapticController

@Composable
fun MostPlayedScreen(
    onNavigateUp: () -> Unit,
    onSongClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: StatsViewModel = hiltViewModel(),
) {
    val songs by viewModel.topSongs.collectAsStateWithLifecycle()
    val artists by viewModel.topArtists.collectAsStateWithLifecycle()
    val genres by viewModel.genreHistogram.collectAsStateWithLifecycle()

    MostPlayedContent(
        songs = songs,
        artists = artists,
        genres = genres,
        onNavigateUp = onNavigateUp,
        onSongClick = onSongClick,
        onArtistClick = onArtistClick,
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

@Composable
private fun MostPlayedContent(
    songs: List<SongPlayCount>,
    artists: List<ArtistPlayCount>,
    genres: List<GenrePlayCount>,
    onNavigateUp: () -> Unit,
    onSongClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val haptic = LocalHapticController.current
    var tab by remember { mutableStateOf(StatsTab.SONGS) }

    Scaffold(
        modifier = modifier
            .padding(contentPadding)
            .consumeWindowInsets(contentPadding),
        contentWindowInsets = WindowInsets(0),
        topBar = { InamiTopBar(title = "Most played", onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            SecondaryTabRow(selectedTabIndex = tab.ordinal) {
                StatsTab.entries.forEach { entry ->
                    Tab(
                        selected = tab == entry,
                        onClick = { haptic.quickClick(); tab = entry },
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        text = { Text(entry.title()) },
                    )
                }
            }
            when (tab) {
                StatsTab.SONGS -> RankedList(
                    items = songs,
                    emptyMessage = "No plays recorded yet",
                    key = { it.songId },
                ) { index, item ->
                    ListItem(
                        modifier = Modifier.clickable { haptic.quickClick(); onSongClick(item.songId) },
                        leadingContent = { RankBadge(index + 1) },
                        headlineContent = { Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingContent = { Text(countOf(item.playCount, "play")) },
                    )
                }

                StatsTab.ARTISTS -> RankedList(
                    items = artists,
                    emptyMessage = "No plays recorded yet",
                    key = { it.artistId },
                ) { index, item ->
                    ListItem(
                        modifier = Modifier.clickable { haptic.quickClick(); onArtistClick(item.artistId) },
                        leadingContent = { RankBadge(index + 1) },
                        headlineContent = { Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingContent = { Text(countOf(item.playCount, "play")) },
                    )
                }

                StatsTab.GENRES -> {
                    val max = genres.maxOfOrNull { it.playCount }?.takeIf { it > 0 } ?: 1
                    RankedList(items = genres, emptyMessage = "No plays recorded yet", key = { it.genre }) { _, item ->
                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text(item.genre, style = MaterialTheme.typography.bodyLarge)
                            LinearProgressIndicator(
                                progress = { item.playCount.toFloat() / max.toFloat() },
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            )
                            Text(
                                countOf(item.playCount, "play"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> RankedList(
    items: List<T>,
    emptyMessage: String,
    key: (T) -> Any,
    row: @Composable (index: Int, item: T) -> Unit,
) {
    if (items.isEmpty()) {
        EmptyState(message = emptyMessage)
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        itemsIndexed(items, key = { _, item -> key(item) }) { index, item -> row(index, item) }
    }
}

@Composable
private fun RankBadge(rank: Int) {
    Box(
        modifier = Modifier.size(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = "$rank", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

private fun StatsTab.title(): String = when (this) {
    StatsTab.SONGS -> "Songs"
    StatsTab.ARTISTS -> "Artists"
    StatsTab.GENRES -> "Genres"
}

@Preview(showBackground = true)
@Composable
private fun MostPlayedContentPreview() {
    InamiTheme {
        MostPlayedContent(
            songs = listOf(
                SongPlayCount(1, "Moonlight Sunrise", 42, 0L),
                SongPlayCount(2, "Ditto", 24, 0L)
            ),
            artists = listOf(
                ArtistPlayCount(1, "TWICE", 128),
                ArtistPlayCount(2, "NewJeans", 86)
            ),
            genres = listOf(
                GenrePlayCount("K-Pop", 256),
                GenrePlayCount("Pop", 128)
            ),
            onNavigateUp = {},
            onSongClick = {},
            onArtistClick = {}
        )
    }
}

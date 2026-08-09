package com.tanos.inami.feature.library.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.util.formatLocalizedInteger
import com.tanos.inami.feature.library.R
import com.tanos.inami.model.Song

@OptIn(ExperimentalMaterial3Api::class)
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
    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = viewModel::refresh,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            item {
                HomeActionGrid(
                    onOpenTracks = onOpenTracks,
                    onOpenRecentlyPlayed = onOpenRecentlyPlayed,
                    onOpenMostPlayed = onOpenMostPlayed,
                    onOpenFavourites = onOpenFavourites,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 960.dp)
                        .padding(start = 12.dp, top = 10.dp, end = 12.dp),
                )
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 960.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HomeSectionTitle(
                        title = "Made for your library",
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = viewModel::refresh,
                        enabled = !state.isRefreshing,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.refresh_suggestions),
                        )
                    }
                }
            }
            item {
                SuggestionMosaic(
                    songs = state.suggestions,
                    onSongClick = onSongClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 960.dp)
                        .padding(horizontal = 12.dp),
                )
            }
            item {
                HomeSectionTitle(
                    title = "Top artists",
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 960.dp)
                        .padding(horizontal = 16.dp),
                )
            }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 960.dp),
                ) {
                    items(state.topArtists, key = HomeArtist::id) { artist ->
                        HomeArtistItem(artist, onArtistClick)
                    }
                }
            }
            if (state.recentSongs.isNotEmpty()) {
                item {
                    HomeSectionTitle(
                        title = "Recently added",
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 960.dp)
                            .padding(horizontal = 16.dp),
                    )
                }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 960.dp),
                    ) {
                        items(state.recentSongs, key = Song::id) { song ->
                            HomeSongTile(song, onSongClick)
                        }
                    }
                }
            }
            if (state.genreTags.size > 6) {
                item(key = "home_genre_cloud") {
                    HomeGenreTagCloudSection(
                        tags = state.genreTags,
                        onGenreClick = { tag -> onGenreClick(tag.genreId, tag.name) },
                        onSeeAllClick = onOpenGenres,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 960.dp)
                            .padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeActionGrid(
    onOpenTracks: () -> Unit,
    onOpenRecentlyPlayed: () -> Unit,
    onOpenMostPlayed: () -> Unit,
    onOpenFavourites: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeAction(
                title = "Recently played",
                icon = { Icon(Icons.Filled.AccessTime, null) },
                onClick = onOpenRecentlyPlayed,
                modifier = Modifier.weight(1f),
            )
            HomeAction(
                title = "Date added",
                icon = { Icon(Icons.Filled.DateRange, null) },
                onClick = onOpenTracks,
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HomeAction(
                title = "Most played",
                icon = { Icon(Icons.Filled.QueryStats, null) },
                onClick = onOpenMostPlayed,
                modifier = Modifier.weight(1f),
            )
            HomeAction(
                title = "Favourites",
                icon = { Icon(Icons.Filled.Favorite, null) },
                onClick = onOpenFavourites,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HomeAction(
    title: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon()
            Text(title, style = MaterialTheme.typography.labelLarge)
        }
    }
}

private val SuggestionMosaicGap = 10.dp
private const val MaximumSuggestionCount = 9

internal data class SuggestionMosaicLayout(
    val visibleCount: Int,
    val compactCount: Int,
    val bottomCount: Int,
)

internal fun suggestionMosaicLayout(itemCount: Int): SuggestionMosaicLayout {
    val visibleCount = itemCount.coerceIn(0, MaximumSuggestionCount)
    return if (visibleCount < 4) {
        SuggestionMosaicLayout(
            visibleCount = visibleCount,
            compactCount = visibleCount,
            bottomCount = 0,
        )
    } else {
        SuggestionMosaicLayout(
            visibleCount = visibleCount,
            compactCount = 0,
            bottomCount = visibleCount - 4,
        )
    }
}

@Composable
private fun SuggestionMosaic(
    songs: List<Song>,
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier) {
        val smallCard = (maxWidth - SuggestionMosaicGap * 4f) / 5f
        val largeCard = smallCard * 2f + SuggestionMosaicGap
        val layout = suggestionMosaicLayout(songs.size)
        val visibleSongs = songs.take(layout.visibleCount)

        when {
            visibleSongs.isEmpty() -> {
                Text(
                    "Play a few songs to build suggestions.",
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            layout.compactCount > 0 -> {
                Row(horizontalArrangement = Arrangement.spacedBy(SuggestionMosaicGap)) {
                    visibleSongs.forEach { song ->
                        key(song.id) {
                            SuggestionArtwork(
                                song = song,
                                size = smallCard,
                                onSongClick = onSongClick,
                            )
                        }
                    }
                }
            }

            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(SuggestionMosaicGap)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(SuggestionMosaicGap)) {
                        key(visibleSongs[0].id) {
                            SuggestionArtwork(
                                song = visibleSongs[0],
                                size = largeCard,
                                onSongClick = onSongClick,
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(SuggestionMosaicGap)) {
                            visibleSongs.slice(1..2).forEach { song ->
                                key(song.id) {
                                    SuggestionArtwork(
                                        song = song,
                                        size = smallCard,
                                        onSongClick = onSongClick,
                                    )
                                }
                            }
                        }
                        key(visibleSongs[3].id) {
                            SuggestionArtwork(
                                song = visibleSongs[3],
                                size = largeCard,
                                onSongClick = onSongClick,
                            )
                        }
                    }
                    if (layout.bottomCount > 0) {
                        Row(horizontalArrangement = Arrangement.spacedBy(SuggestionMosaicGap)) {
                            visibleSongs.drop(4).forEach { song ->
                                key(song.id) {
                                    SuggestionArtwork(
                                        song = song,
                                        size = smallCard,
                                        onSongClick = onSongClick,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionArtwork(
    song: Song,
    size: androidx.compose.ui.unit.Dp,
    onSongClick: (Long) -> Unit,
) {
    ArtworkImage(
        model = song.artworkUri,
        contentDescription = song.title,
        modifier = Modifier
            .size(size)
            .clickable { onSongClick(song.id) },
        shape = RoundedCornerShape(18.dp),
    )
}

@Composable
private fun HomeArtistItem(
    artist: HomeArtist,
    onClick: (Long) -> Unit,
) {
    Column(
        modifier = Modifier
            .width(112.dp)
            .clickable { onClick(artist.id) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ArtworkImage(
            model = artist.artworkUri,
            contentDescription = artist.name,
            modifier = Modifier
                .size(100.dp)
                .clip(CircleShape),
            shape = CircleShape,
        )
        Text(
            artist.name,
            modifier = Modifier.padding(top = 8.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            "${formatLocalizedInteger(artist.playCount)} plays",
            maxLines = 1,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HomeSongTile(
    song: Song,
    onSongClick: (Long) -> Unit,
) {
    Column(
        modifier = Modifier
            .width(132.dp)
            .clickable { onSongClick(song.id) },
    ) {
        ArtworkImage(
            model = song.artworkUri,
            contentDescription = song.title,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            shape = RoundedCornerShape(18.dp),
        )
        Text(
            song.title,
            modifier = Modifier.padding(top = 8.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            song.artist,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HomeSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        title,
        modifier = modifier,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
    )
}

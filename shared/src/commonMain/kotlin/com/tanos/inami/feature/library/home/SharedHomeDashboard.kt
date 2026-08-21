package com.tanos.inami.feature.library.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.model.Song

data class SharedHomeArtist(
    val id: Long,
    val name: String,
    val artworkUri: String?,
    val playCount: Int,
)

data class SharedHomeGenre(
    val id: Long,
    val name: String,
    val playCount: Int,
    val trackCount: Int,
)

data class SharedHomeUiState(
    val recentSongs: List<Song> = emptyList(),
    val suggestions: List<Song> = emptyList(),
    val topArtists: List<SharedHomeArtist> = emptyList(),
    val genres: List<SharedHomeGenre> = emptyList(),
    val isRefreshing: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardContent(
    state: SharedHomeUiState,
    onSongClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onOpenTracks: () -> Unit,
    onOpenRecentlyPlayed: () -> Unit,
    onOpenMostPlayed: () -> Unit,
    onOpenFavourites: () -> Unit,
    onGenreClick: (Long, String) -> Unit,
    onOpenGenres: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            item("home-actions") {
                HomeActionGrid(
                    onOpenTracks,
                    onOpenRecentlyPlayed,
                    onOpenMostPlayed,
                    onOpenFavourites,
                    Modifier.fillMaxWidth().widthIn(max = 1080.dp).padding(start = 12.dp, top = 10.dp, end = 12.dp),
                )
            }
            item("home-suggestions-title") {
                Row(
                    Modifier.fillMaxWidth().widthIn(max = 1080.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HomeSectionTitle("Made for your library", Modifier.weight(1f))
                    IconButton(onClick = onRefresh, enabled = !state.isRefreshing) {
                        Icon(Icons.Filled.Refresh, "Refresh suggestions")
                    }
                }
            }
            item("home-suggestions") {
                SuggestionMosaic(
                    state.suggestions,
                    onSongClick,
                    Modifier.fillMaxWidth().widthIn(max = 1080.dp).padding(horizontal = 12.dp),
                )
            }
            if (state.topArtists.isNotEmpty()) {
                item("home-artists-title") {
                    HomeSectionTitle("Top artists", Modifier.fillMaxWidth().widthIn(max = 1080.dp).padding(horizontal = 16.dp))
                }
                item("home-artists") {
                    AnimatedVisibility(visible = true, enter = fadeIn() + slideInVertically { it / 6 }) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxWidth().widthIn(max = 1080.dp),
                        ) {
                            items(state.topArtists, key = SharedHomeArtist::id) { HomeArtistItem(it, onArtistClick) }
                        }
                    }
                }
            }
            if (state.recentSongs.isNotEmpty()) {
                item("home-recent-title") {
                    HomeSectionTitle("Recently added", Modifier.fillMaxWidth().widthIn(max = 1080.dp).padding(horizontal = 16.dp))
                }
                item("home-recent") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth().widthIn(max = 1080.dp),
                    ) {
                        items(state.recentSongs, key = Song::id) { HomeSongTile(it, onSongClick) }
                    }
                }
            }
            if (state.genres.size > 6) {
                item("home-genres") {
                    HomeGenreSection(
                        state.genres,
                        onGenreClick,
                        onOpenGenres,
                        Modifier.fillMaxWidth().widthIn(max = 1080.dp).padding(horizontal = 16.dp, vertical = 8.dp),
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
    modifier: Modifier,
) = BoxWithConstraints(modifier) {
    val actions = listOf(
        Triple("Recently played", Icons.Filled.AccessTime, onOpenRecentlyPlayed),
        Triple("Date added", Icons.Filled.DateRange, onOpenTracks),
        Triple("Most played", Icons.Filled.QueryStats, onOpenMostPlayed),
        Triple("Favourites", Icons.Filled.Favorite, onOpenFavourites),
    )
    if (maxWidth >= 720.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.forEach { (title, icon, action) -> HomeAction(title, { Icon(icon, null) }, action, Modifier.weight(1f)) }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (title, icon, action) -> HomeAction(title, { Icon(icon, null) }, action, Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun HomeAction(title: String, icon: @Composable () -> Unit, onClick: () -> Unit, modifier: Modifier) {
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon()
            Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal data class SharedSuggestionMosaicLayout(val visibleCount: Int, val compactCount: Int, val bottomCount: Int)

internal fun sharedSuggestionMosaicLayout(itemCount: Int): SharedSuggestionMosaicLayout {
    val count = itemCount.coerceIn(0, 9)
    return if (count < 4) SharedSuggestionMosaicLayout(count, count, 0) else SharedSuggestionMosaicLayout(count, 0, count - 4)
}

@Composable
private fun SuggestionMosaic(songs: List<Song>, onSongClick: (Long) -> Unit, modifier: Modifier) = BoxWithConstraints(modifier) {
    val gap = 10.dp
    val columns = if (maxWidth >= 760.dp) 7 else 5
    val small = (maxWidth - gap * (columns - 1)) / columns
    val large = small * 2 + gap
    val layout = sharedSuggestionMosaicLayout(songs.size)
    val visible = songs.take(layout.visibleCount)
    when {
        visible.isEmpty() -> Text("Play a few songs to build suggestions.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        layout.compactCount > 0 -> Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            visible.forEach { song -> key(song.id) { SuggestionArtwork(song, small, onSongClick) } }
        }
        else -> Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                SuggestionArtwork(visible[0], large, onSongClick)
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    visible.slice(1..2).forEach { SuggestionArtwork(it, small, onSongClick) }
                }
                SuggestionArtwork(visible[3], large, onSongClick)
            }
            if (layout.bottomCount > 0) Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                visible.drop(4).forEach { SuggestionArtwork(it, small, onSongClick) }
            }
        }
    }
}

@Composable
private fun SuggestionArtwork(song: Song, size: Dp, onSongClick: (Long) -> Unit) {
    ArtworkImage(song.artworkUri, song.title, Modifier.size(size).clickable { onSongClick(song.id) }, RoundedCornerShape(18.dp))
}

@Composable
private fun HomeArtistItem(artist: SharedHomeArtist, onClick: (Long) -> Unit) {
    Column(Modifier.width(112.dp).clickable { onClick(artist.id) }, horizontalAlignment = Alignment.CenterHorizontally) {
        ArtworkImage(artist.artworkUri, artist.name, Modifier.size(100.dp).clip(CircleShape), CircleShape)
        Text(artist.name, Modifier.padding(top = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
        Text("${artist.playCount} plays", maxLines = 1, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HomeSongTile(song: Song, onSongClick: (Long) -> Unit) {
    Column(Modifier.width(132.dp).clickable { onSongClick(song.id) }) {
        ArtworkImage(song.artworkUri, song.title, Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(18.dp))
        Text(song.title, Modifier.padding(top = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
        Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeGenreSection(
    genres: List<SharedHomeGenre>,
    onGenreClick: (Long, String) -> Unit,
    onOpenGenres: () -> Unit,
    modifier: Modifier,
) {
    SharedHomeGenreCloudSection(genres, onGenreClick, onOpenGenres, modifier)
}

@Composable
private fun HomeSectionTitle(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
}

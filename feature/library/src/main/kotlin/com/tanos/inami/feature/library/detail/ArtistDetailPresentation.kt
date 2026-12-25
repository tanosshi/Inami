@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.tanos.inami.feature.library.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.PagerSwipeHaptics
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.LocalNowPlaying
import com.tanos.inami.feature.library.playlist.CollectionActionRow
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import kotlinx.coroutines.launch

@Composable
fun ArtistDetailPresentation(
    backdropUri: String?,
    title: String,
    subtitle: String,
    songs: List<Song>,
    favoriteSongIds: Set<Long>,
    onlineSongs: List<RemoteTrack>,
    onlineLoading: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onSongClick: (Song) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song) -> Unit,
    onOpenLocalSongs: (() -> Unit)?,
    onOnlineSongClick: (RemoteTrack) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    selectedSongIds: Set<Long> = emptySet(),
    onNavigateUp: (() -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    onOnlineSongOptions: (RemoteTrack) -> Unit = {},
    onOpenOnlineSongs: (() -> Unit)? = null,
    onlineResolvingIds: Set<String> = emptySet(),
    leadingActions: @Composable RowScope.() -> Unit = {},
) {
    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val maxContentWidth = if (maxWidth >= 720.dp) 1_100.dp else maxWidth
        ArtistDetailColumn(
            footer = footer,
            backdropUri = backdropUri,
            title = title,
            subtitle = subtitle,
            songs = songs,
            favoriteSongIds = favoriteSongIds,
            onlineSongs = onlineSongs,
            onlineLoading = onlineLoading,
            onPlay = onPlay,
            onShuffle = onShuffle,
            leadingActions = leadingActions,
            onSongClick = onSongClick,
            onSongSelect = onSongSelect,
            onSongOptions = onSongOptions,
            onOpenLocalSongs = onOpenLocalSongs,
            onOnlineSongClick = onOnlineSongClick,
            contentPadding = contentPadding,
            selectedSongIds = selectedSongIds,
            onNavigateUp = onNavigateUp,
            onOnlineSongOptions = onOnlineSongOptions,
            onOpenOnlineSongs = onOpenOnlineSongs,
            onlineResolvingIds = onlineResolvingIds,
            modifier = Modifier.align(Alignment.TopCenter).widthIn(max = maxContentWidth).fillMaxHeight(),
        )
    }
}

@Composable
private fun ArtistDetailColumn(
    backdropUri: String?,
    title: String,
    subtitle: String,
    songs: List<Song>,
    favoriteSongIds: Set<Long>,
    onlineSongs: List<RemoteTrack>,
    onlineLoading: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onSongClick: (Song) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song) -> Unit,
    onOpenLocalSongs: (() -> Unit)?,
    onOnlineSongClick: (RemoteTrack) -> Unit,
    contentPadding: PaddingValues,
    selectedSongIds: Set<Long>,
    onNavigateUp: (() -> Unit)?,
    modifier: Modifier,
    footer: (@Composable () -> Unit)? = null,
    onOnlineSongOptions: (RemoteTrack) -> Unit = {},
    onOpenOnlineSongs: (() -> Unit)? = null,
    onlineResolvingIds: Set<String> = emptySet(),
    leadingActions: @Composable RowScope.() -> Unit = {},
) {
    val background = MaterialTheme.colorScheme.background
    val pages = remember(songs, favoriteSongIds) { rankedArtistSongs(songs, favoriteSongIds).chunked(5) }
    val pagerState = rememberPagerState(pageCount = { pages.size })
    PagerSwipeHaptics(pagerState)
    val scope = rememberCoroutineScope()
    LaunchedEffect(pages.size) {
        if (pages.isNotEmpty() && pagerState.currentPage > pages.lastIndex) pagerState.scrollToPage(pages.lastIndex)
    }
    LazyColumn(
        modifier = modifier.background(background),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
    ) {
        item {
            Box(Modifier.fillMaxWidth().height(360.dp)) {
                ArtworkImage(
                    backdropUri,
                    null,
                    Modifier.fillMaxSize(),
                    RoundedCornerShape(0.dp),
                    contentScale = ContentScale.Crop,
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to background.copy(alpha = 0.15f),
                                0.55f to background.copy(alpha = 0.55f),
                                1f to background,
                            ),
                        ),
                    ),
                )
                if (onNavigateUp != null) {
                    InamiTooltip("Back", modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp)) {
                        IconButton(onClick = onNavigateUp, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                }
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(24.dp, 16.dp)) {
                    Text(title, style = MaterialTheme.typography.displaySmallEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        item {
            CollectionActionRow(
                enabled = songs.isNotEmpty() || onlineSongs.isNotEmpty(),
                onPlay = onPlay,
                onShuffle = onShuffle,
                modifier = Modifier.padding(start = 8.dp, end = 20.dp, top = 14.dp, bottom = 14.dp),
                leadingActions = leadingActions,
            )
        }
        if (songs.isNotEmpty()) {
            item { ArtistSectionHeader("Songs", onOpenLocalSongs) }
            item {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxWidth().height((pages.firstOrNull()?.size.orZero() * ARTIST_SONG_ROW_HEIGHT_DP).dp),
                    beyondViewportPageCount = 1,
                ) { page ->
                    Column {
                        pages.getOrNull(page).orEmpty().forEachIndexed { index, song ->
                            CollectionSongRow(
                                index,
                                song,
                                showCover = true,
                                selected = song.id in selectedSongIds,
                                current = song.id == LocalNowPlaying.current.songId,
                                onClick = { onSongClick(song) },
                                onLongClick = { onSongSelect(song) },
                                onOptions = { onSongOptions(song) },
                            )
                        }
                    }
                }
            }
            if (pages.size > 1) item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) } },
                        enabled = pagerState.currentPage > 0,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Previous songs")
                    }
                    Text("${pagerState.currentPage + 1}/${pages.size}", modifier = Modifier.padding(horizontal = 12.dp))
                    IconButton(
                        onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } },
                        enabled = pagerState.currentPage < pages.lastIndex,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, "Next songs")
                    }
                }
            }
        }
        if (onlineSongs.isNotEmpty() || onlineLoading || onOpenOnlineSongs != null) {
            item(key = "online-header") {
                ArtistSectionHeader(
                    title = "Online songs",
                    onClick = onOpenOnlineSongs,
                    loading = onlineLoading,
                )
            }
        }
        if (onlineSongs.isNotEmpty()) {
            items(onlineSongs.take(ARTIST_ONLINE_PREVIEW), key = { "online:${it.backend}:${it.sourceId}" }) { track ->
                ArtistOnlineSongRow(
                    track = track,
                    resolving = track.sourceId in onlineResolvingIds,
                    onClick = { onOnlineSongClick(track) },
                    onOptions = { onOnlineSongOptions(track) },
                    modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                )
            }
        } else if (onlineLoading) {
            item(key = "online-loading") {
                Text(
                    "Looking for songs by $title…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        if (songs.isEmpty() && onlineSongs.isEmpty() && !onlineLoading && onOpenOnlineSongs == null) item { EmptyCollection(CollectionDetailKind.Album) }
        footer?.let { content -> item(key = "artist-footer") { content() } }
    }
}

@Composable
internal fun ArtistSectionHeader(title: String, onClick: (() -> Unit)?, loading: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 12.dp).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.weight(1f))
        if (loading) LoadingIndicator(Modifier.size(24.dp).padding(end = 4.dp))
        if (onClick != null) IconButton(onClick, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Show more $title")
        }
    }
}

internal fun rankedArtistSongs(songs: List<Song>, favoriteSongIds: Set<Long>): List<Song> = songs.sortedWith(
    compareByDescending<Song> { it.id in favoriteSongIds }
        .thenBy { it.album.lowercase() }
        .thenBy { it.discNumber }
        .thenBy { it.trackNumber.takeIf { number -> number > 0 } ?: Int.MAX_VALUE }
        .thenBy { it.title.lowercase() }
        .thenBy { it.id },
)

private fun Int?.orZero(): Int = this ?: 0

// CollectionSongRow with a cover: 50 dp art, 14 dp inner and 4 dp outer padding, plus room for a larger font.
private const val ARTIST_SONG_ROW_HEIGHT_DP = 70

@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.tanos.inami.feature.library.detail

import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalLayoutDirection
import com.tanos.inami.feature.library.playlist.CollectionLikeButton
import com.tanos.inami.feature.library.playlist.PosterCollectionHeader
import com.tanos.inami.feature.library.playlist.PosterTopBar
import com.tanos.inami.feature.library.playlist.headerCollapseFraction
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.PagerSwipeHaptics
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.NowPlayingArtworkOverlay
import com.tanos.inami.designsystem.component.LocalNowPlaying
import com.tanos.inami.designsystem.component.NowPlayingBars
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.component.ReorderHandle
import com.tanos.inami.designsystem.component.ReorderState
import com.tanos.inami.designsystem.component.rememberReorderState
import com.tanos.inami.designsystem.component.reorderableRow
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.CatalogTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.YouTubeMusicPlaylist
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material3.Surface
import androidx.compose.material3.HorizontalDivider
import kotlinx.coroutines.launch

enum class CollectionDetailKind { Album, Playlist }

@Composable
fun CollectionDetailPresentation(
    kind: CollectionDetailKind,
    artworkUri: String?,
    title: String,
    metadata: String,
    songs: List<Song>,
    liked: Boolean,
    onToggleLiked: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onSongClick: (Song) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    selectedSongIds: Set<Long> = emptySet(),
    currentSongId: Long? = null,
    onAddMusic: (() -> Unit)? = null,
    onCollectionOptions: (() -> Unit)? = null,
    onNavigateUp: (() -> Unit)? = null,
    showSongCovers: Boolean = true,
    missingSongs: List<CatalogTrack> = emptyList(),
    missingSongsLoading: Boolean = false,
    missingSongsError: String? = null,
    missingSongLoadingKeys: Set<String> = emptySet(),
    onMissingSongClick: (CatalogTrack) -> Unit = {},
    onMissingSongOptions: (CatalogTrack) -> Unit = {},
    /** Playlists the active device may edit show drag handles; null hides them. */
    onMoveSong: ((from: Int, to: Int) -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    /** Follows the playlist page's Poster style: full-bleed cover under a top bar that fills in on scroll. */
    poster: Boolean = false,
    artist: String? = null,
    onOpenArtist: (() -> Unit)? = null,
) {
    val reorder = rememberReorderState()
    val rowHeightPx = with(LocalDensity.current) { DETAIL_ROW_HEIGHT.toPx() }
    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val wide = maxWidth >= 720.dp
        if (wide) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 1_180.dp)
                    .fillMaxSize()
                    .padding(contentPadding)
                    .padding(horizontal = 24.dp, vertical = 18.dp)
                    .padding(top = if (onNavigateUp == null) 0.dp else 52.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                CollectionHero(
                    kind = kind,
                    artworkUri = artworkUri,
                    title = title,
                    metadata = metadata,
                    liked = liked,
                    enabled = songs.isNotEmpty(),
                    onToggleLiked = onToggleLiked,
                    onPlay = onPlay,
                    onShuffle = onShuffle,
                    onAddMusic = onAddMusic,
                    onCollectionOptions = onCollectionOptions,
                    artist = artist,
                    onOpenArtist = onOpenArtist,
                    vertical = true,
                    modifier = Modifier.width(340.dp).fillMaxHeight(),
                )
                SongDetailList(
                    kind = kind,
                    showSongCovers = showSongCovers,
                    songs = songs,
                    selectedSongIds = selectedSongIds,
                    currentSongId = currentSongId ?: LocalNowPlaying.current.songId,
                    onSongClick = onSongClick,
                    onSongSelect = onSongSelect,
                    onSongOptions = onSongOptions,
                    missingSongs = missingSongs,
                    missingSongsLoading = missingSongsLoading,
                    missingSongsError = missingSongsError,
                    missingSongLoadingKeys = missingSongLoadingKeys,
                    onMissingSongClick = onMissingSongClick,
                    onMissingSongOptions = onMissingSongOptions,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    reorder = reorder,
                    rowHeightPx = rowHeightPx,
                    onMoveSong = onMoveSong,
                    footer = footer,
                )
            }
        } else {
            val listState = rememberLazyListState()
            val layoutDirection = LocalLayoutDirection.current
            val listPadding = if (poster) {
                PaddingValues(
                    start = contentPadding.calculateStartPadding(layoutDirection),
                    end = contentPadding.calculateEndPadding(layoutDirection),
                    bottom = contentPadding.calculateBottomPadding(),
                )
            } else {
                contentPadding
            }
            LazyColumn(modifier = Modifier.fillMaxSize(), state = listState, contentPadding = listPadding) {
                if (onNavigateUp != null && !poster) {
                    item(key = "collection-back") {
                        InamiTooltip("Back") {
                            IconButton(onClick = onNavigateUp, modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 4.dp), shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                    }
                }
                item(key = "collection-hero") {
                    if (poster) {
                        val policy = com.tanos.inami.app.LocalBackendUiPolicy.current
                        PosterCollectionHeader(
                            title = title,
                            artwork = artworkUri,
                            caption = metadata,
                            playEnabled = songs.isNotEmpty() && policy.playback && policy.queueEditing,
                            onPlay = onPlay,
                            onShuffle = onShuffle,
                            artist = artist,
                            onOpenArtist = onOpenArtist,
                        ) {
                            CollectionLikeButton(
                                liked = liked,
                                enabled = songs.isNotEmpty() && policy.favoritesEditing,
                                subject = kind.name.lowercase(),
                                onToggle = onToggleLiked,
                            )
                            if (onAddMusic != null && policy.playlistEditing) {
                                InamiTooltip("Add music") {
                                    IconButton(onClick = onAddMusic, shapes = IconButtonDefaults.shapes()) {
                                        Icon(Icons.Filled.Add, contentDescription = "Add music")
                                    }
                                }
                            }
                            if (onCollectionOptions != null) {
                                InamiTooltip("Collection options") {
                                    IconButton(onClick = onCollectionOptions, shapes = IconButtonDefaults.shapes()) {
                                        Icon(Icons.Filled.MoreVert, contentDescription = "Collection options")
                                    }
                                }
                            }
                        }
                    } else CollectionHero(
                        kind = kind,
                        artworkUri = artworkUri,
                        title = title,
                        metadata = metadata,
                        liked = liked,
                        enabled = songs.isNotEmpty(),
                        onToggleLiked = onToggleLiked,
                        onPlay = onPlay,
                        onShuffle = onShuffle,
                        onAddMusic = onAddMusic,
                        onCollectionOptions = onCollectionOptions,
                        artist = artist,
                        onOpenArtist = onOpenArtist,
                        vertical = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (songs.isEmpty() && missingSongs.isEmpty() && !missingSongsLoading) {
                    item { EmptyCollection(kind) }
                } else {
                    itemsIndexed(songs, key = { index, song -> "${song.id}:$index" }) { index, song ->
                        CollectionSongRow(
                            index = index,
                            song = song,
                            showCover = kind == CollectionDetailKind.Playlist && showSongCovers,
                            selected = song.id in selectedSongIds,
                            current = song.id == currentSongId,
                            onClick = { onSongClick(song) },
                            onLongClick = { onSongSelect(song) },
                            onOptions = { onSongOptions(song) },
                            modifier = Modifier.reorderableRow(reorder, index),
                            handle = onMoveSong?.let { move -> { ReorderHandle(reorder, index, songs.size, rowHeightPx, move) } },
                        )
                    }
                }
                missingSongItems(
                    missingSongs,
                    missingSongsLoading,
                    missingSongsError,
                    missingSongLoadingKeys,
                    onMissingSongClick,
                    onMissingSongOptions,
                )
                footer?.let { content -> item(key = "collection-footer") { content() } }
                item { Spacer(Modifier.height(12.dp)) }
            }
            if (poster && onNavigateUp != null) {
                val collapse by remember(listState) { derivedStateOf { headerCollapseFraction(listState) } }
                PosterTopBar(
                    title = title,
                    collapse = { collapse },
                    onNavigateUp = onNavigateUp,
                    topInset = contentPadding.calculateTopPadding(),
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        }
        if (onNavigateUp != null && wide) {
            Row(
                Modifier.align(Alignment.TopCenter).widthIn(max = 1_180.dp).fillMaxWidth().padding(contentPadding).padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                InamiTooltip("Back") {
                    IconButton(onClick = onNavigateUp, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionHero(
    kind: CollectionDetailKind,
    artworkUri: String?,
    title: String,
    metadata: String,
    liked: Boolean,
    enabled: Boolean,
    onToggleLiked: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onAddMusic: (() -> Unit)?,
    onCollectionOptions: (() -> Unit)?,
    artist: String?,
    onOpenArtist: (() -> Unit)?,
    vertical: Boolean,
    modifier: Modifier,
) {
    Column(modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (vertical) {
            ArtworkImage(
                model = artworkUri,
                contentDescription = "$title artwork",
                modifier = Modifier.fillMaxWidth().height(284.dp),
                shape = InamiArtworkShapes.hero,
                contentScale = ContentScale.Crop,
            )
            Spacer(Modifier.height(18.dp))
            CollectionMetadata(title, metadata, liked, enabled, onToggleLiked, onAddMusic, onCollectionOptions, artist, onOpenArtist)
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                ArtworkImage(
                    model = artworkUri,
                    contentDescription = "$title artwork",
                    modifier = Modifier.size(160.dp),
                    shape = InamiArtworkShapes.tile,
                )
                CollectionMetadata(
                    title,
                    metadata,
                    liked,
                    enabled,
                    onToggleLiked,
                    onAddMusic,
                    onCollectionOptions,
                    artist,
                    onOpenArtist,
                    Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        CollectionPlayActions(
            enabled = enabled && com.tanos.inami.app.LocalBackendUiPolicy.current.let { it.playback && it.queueEditing },
            onPlay = onPlay,
            onShuffle = onShuffle,
        )
        if (vertical && kind == CollectionDetailKind.Playlist) {
            Text(
                "Right-click or use ⋮ for actions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

@Composable
private fun CollectionPlayActions(
    enabled: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String = "Shuffle",
    secondaryIcon: ImageVector = Icons.Filled.Shuffle,
) {
    val height = ButtonDefaults.MediumContainerHeight
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = onPlay,
            enabled = enabled,
            shapes = ButtonDefaults.shapesFor(height),
            contentPadding = ButtonDefaults.contentPaddingFor(height),
            modifier = Modifier.weight(1f).heightIn(min = height),
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
            Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
            Text("Play", style = ButtonDefaults.textStyleFor(height))
        }
        FilledTonalButton(
            onClick = onShuffle,
            enabled = enabled,
            shapes = ButtonDefaults.shapesFor(height),
            contentPadding = ButtonDefaults.contentPaddingFor(height),
            modifier = Modifier.weight(1f).heightIn(min = height),
        ) {
            Icon(secondaryIcon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
            Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
            Text(secondaryLabel, style = ButtonDefaults.textStyleFor(height))
        }
    }
}

@Composable
private fun CollectionMetadata(
    title: String,
    metadata: String,
    liked: Boolean,
    enabled: Boolean,
    onToggleLiked: () -> Unit,
    onAddMusic: (() -> Unit)?,
    onCollectionOptions: (() -> Unit)?,
    artist: String?,
    onOpenArtist: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(
            title,
            style = MaterialTheme.typography.headlineMediumEmphasized,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!artist.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            com.tanos.inami.feature.library.playlist.CollectionArtistLink(artist, onOpenArtist)
        }
        Spacer(Modifier.height(4.dp))
        Text(metadata, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Row {
            InamiTooltip(if (liked) "Unlike" else "Like") {
                IconButton(onClick = onToggleLiked, enabled = enabled && com.tanos.inami.app.LocalBackendUiPolicy.current.favoritesEditing, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = if (liked) "Unlike" else "Like",
                    )
                }
            }
            if (onAddMusic != null && com.tanos.inami.app.LocalBackendUiPolicy.current.playlistEditing) {
                InamiTooltip("Add music") {
                    IconButton(onClick = onAddMusic, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Filled.Add, contentDescription = "Add music") }
                }
            }
            if (onCollectionOptions != null) {
                InamiTooltip("Collection options") {
                    IconButton(onClick = onCollectionOptions, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Collection options")
                    }
                }
            }
        }
    }
}

@Composable
private fun SongDetailList(
    kind: CollectionDetailKind,
    showSongCovers: Boolean,
    songs: List<Song>,
    selectedSongIds: Set<Long>,
    currentSongId: Long?,
    onSongClick: (Song) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song) -> Unit,
    missingSongs: List<CatalogTrack>,
    missingSongsLoading: Boolean,
    missingSongsError: String?,
    missingSongLoadingKeys: Set<String>,
    onMissingSongClick: (CatalogTrack) -> Unit,
    onMissingSongOptions: (CatalogTrack) -> Unit,
    modifier: Modifier,
    reorder: ReorderState,
    rowHeightPx: Float,
    onMoveSong: ((from: Int, to: Int) -> Unit)?,
    footer: (@Composable () -> Unit)? = null,
) {
    LazyColumn(modifier) {
        if (songs.isEmpty() && missingSongs.isEmpty() && !missingSongsLoading) item { EmptyCollection(kind) }
        itemsIndexed(songs, key = { index, song -> "${song.id}:$index" }) { index, song ->
            CollectionSongRow(
                index = index,
                song = song,
                showCover = kind == CollectionDetailKind.Playlist && showSongCovers,
                selected = song.id in selectedSongIds,
                current = song.id == currentSongId,
                onClick = { onSongClick(song) },
                onLongClick = { onSongSelect(song) },
                onOptions = { onSongOptions(song) },
                modifier = Modifier.reorderableRow(reorder, index),
                handle = onMoveSong?.let { move -> { ReorderHandle(reorder, index, songs.size, rowHeightPx, move) } },
            )
        }
        missingSongItems(
            missingSongs,
            missingSongsLoading,
            missingSongsError,
            missingSongLoadingKeys,
            onMissingSongClick,
            onMissingSongOptions,
        )
        footer?.let { content -> item(key = "collection-footer") { content() } }
    }
}

private fun LazyListScope.missingSongItems(
    missingSongs: List<CatalogTrack>,
    loading: Boolean,
    error: String?,
    loadingKeys: Set<String>,
    onClick: (CatalogTrack) -> Unit,
    onOptions: (CatalogTrack) -> Unit,
) {
    if (error != null) item(key = "missing-error") {
        Text(
            error,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    if (loading) item(key = "missing-loading") {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LoadingIndicator(Modifier.size(20.dp))
            Text("Checking for missing tracks…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (missingSongs.isNotEmpty()) {
        item(key = "missing-header") {
            Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                Text(
                    "Missing",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                )
            }
        }
        items(missingSongs.size, key = { "missing:${missingSongs[it].trackNumber}:${missingSongs[it].title}" }) { index ->
            val track = missingSongs[index]
            val resolving = track.title in loadingKeys
            ListItem(
                modifier = Modifier.combinedClickable(onClick = { onClick(track) }, onLongClick = { onOptions(track) }),
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingContent = {
                    Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
                        Text(track.trackNumber.takeIf { it > 0 }?.toString() ?: "–", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                trailingContent = {
                    if (resolving) LoadingIndicator(Modifier.size(22.dp))
                    else IconButton(onClick = { onOptions(track) }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Options for ${track.title}")
                    }
                },
            )
        }
    }
}

@Composable
internal fun CollectionSongRow(
    index: Int,
    song: Song,
    showCover: Boolean,
    selected: Boolean,
    current: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
    handle: (@Composable () -> Unit)? = null,
) {
    val color by animateColorAsState(
        when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            else -> Color.Transparent
        },
        animationSpec = InamiMotion.current.fastEffects(),
        label = "detail-song-color",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(MaterialTheme.shapes.large)
            .background(color)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(start = 8.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showCover) {
            val artworkShape = InamiArtworkShapes.thumbnail
            Box(Modifier.size(50.dp)) {
                ArtworkImage(song.artworkUri, null, Modifier.fillMaxSize(), artworkShape)
                if (current) {
                    NowPlayingArtworkOverlay(playing = false, shape = artworkShape, modifier = Modifier.fillMaxSize())
                }
            }
            Spacer(Modifier.width(12.dp))
        } else {
            Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
                if (current) {
                    NowPlayingBars(
                        playing = false,
                        modifier = Modifier.size(20.dp).semantics { contentDescription = "Currently playing" },
                    )
                } else {
                    Text(
                        (index + 1).toString(),
                        style = MaterialTheme.typography.labelLarge.tabularFigures(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                style = if (current) {
                    MaterialTheme.typography.titleMediumEmphasized
                } else {
                    MaterialTheme.typography.titleMedium
                },
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                buildString {
                    append(song.artist)
                    if (song.durationMs > 0) append(" · ${formatDuration(song.durationMs)}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        InamiTooltip("Track options") {
            IconButton(onClick = onOptions, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Filled.MoreVert, contentDescription = "Track options") }
        }
        handle?.invoke()
    }
}

@Composable
internal fun ArtistOnlineSongRow(
    track: RemoteTrack,
    resolving: Boolean,
    onClick: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(MaterialTheme.shapes.large)
            .combinedClickable(
                enabled = !resolving,
                onClick = onClick,
                onLongClick = {
                    haptic.accordionUnfold()
                    onOptions()
                },
            )
            .padding(start = 8.dp, end = 0.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            ArtworkImage(track.thumbnailUrl, null, Modifier.size(50.dp), InamiArtworkShapes.thumbnail)
            if (resolving) LoadingIndicator(Modifier.size(26.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                buildString {
                    append(track.artist.orEmpty())
                    if (track.durationMs > 0) append(" · ${formatDuration(track.durationMs)}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        InamiTooltip("More actions for ${track.title}") {
            IconButton(
                onClick = {
                    haptic.accordionUnfold()
                    onOptions()
                },
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More actions for ${track.title}")
            }
        }
    }
}

internal const val ARTIST_ONLINE_PREVIEW = 8

/** A song row: 50dp artwork plus padding. Drag distance is converted to positions with it. */
private val DETAIL_ROW_HEIGHT = 68.dp

@Composable
private fun EmptyCollection(kind: CollectionDetailKind) {
    InamiEmptyState(
        message = "This ${kind.name.lowercase()} is empty",
        hint = "No indexed tracks found.",
        compact = true,
        modifier = Modifier.padding(vertical = 16.dp),
    )
}

@Composable
fun YouTubeMusicPlaylistPresentation(
    playlistId: String,
    title: String,
    thumbnailUrl: String?,
    tracks: List<RemoteTrack>,
    loading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onPlayTrack: (RemoteTrack, List<RemoteTrack>) -> Unit,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    onCollectionOptions: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val wide = maxWidth >= 720.dp
        if (wide) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 1_180.dp)
                    .fillMaxSize()
                    .padding(contentPadding)
                    .padding(horizontal = 24.dp, vertical = 18.dp)
                    .padding(top = 52.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                OnlineCollectionHero(
                    artworkUri = thumbnailUrl ?: tracks.firstOrNull()?.thumbnailUrl,
                    title = title,
                    metadata = if (loading) "Loading..." else "${tracks.size} tracks",
                    enabled = tracks.isNotEmpty(),
                    onPlay = onPlayAll,
                    onShuffle = onShuffle,
                    onCollectionOptions = onCollectionOptions,
                    vertical = true,
                    modifier = Modifier.width(340.dp).fillMaxHeight(),
                )
                OnlineTrackList(
                    tracks = tracks,
                    loading = loading,
                    error = error,
                    onPlayTrack = onPlayTrack,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
                item(key = "collection-back") {
                    InamiTooltip("Back") {
                        IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 4.dp), shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                }
                item(key = "collection-hero") {
                    OnlineCollectionHero(
                        artworkUri = thumbnailUrl ?: tracks.firstOrNull()?.thumbnailUrl,
                        title = title,
                        metadata = if (loading) "Loading..." else "${tracks.size} tracks",
                        enabled = tracks.isNotEmpty(),
                        onPlay = onPlayAll,
                        onShuffle = onShuffle,
                        vertical = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (tracks.isEmpty() && !loading) {
                    item { 
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text(error ?: "This playlist is empty", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    itemsIndexed(tracks, key = { _, track -> track.sourceId }) { index, track ->
                        OnlineTrackRow(
                            index = index,
                            track = track,
                            onClick = { onPlayTrack(track, tracks) },
                        )
                    }
                }
                if (loading) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            LoadingIndicator()
                        }
                    }
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
        if (wide) {
            Row(
                Modifier.align(Alignment.TopCenter).widthIn(max = 1_180.dp).fillMaxWidth().padding(contentPadding).padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                InamiTooltip("Back") {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineCollectionHero(
    artworkUri: String?,
    title: String,
    metadata: String,
    enabled: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onCollectionOptions: (() -> Unit)? = null,
    vertical: Boolean,
    modifier: Modifier,
) {
    Column(modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (vertical) {
            ArtworkImage(
                model = artworkUri,
                contentDescription = "$title artwork",
                modifier = Modifier.fillMaxWidth().height(284.dp),
                shape = InamiArtworkShapes.hero,
                contentScale = ContentScale.Crop,
            )
            Spacer(Modifier.height(18.dp))
            Text(title, style = MaterialTheme.typography.headlineMediumEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(metadata, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                ArtworkImage(
                    model = artworkUri,
                    contentDescription = "$title artwork",
                    modifier = Modifier.size(160.dp),
                    shape = InamiArtworkShapes.tile,
                )
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.headlineMediumEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(metadata, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        CollectionPlayActions(
            enabled = enabled && com.tanos.inami.app.LocalBackendUiPolicy.current.let { it.playback && it.queueEditing },
            onPlay = onPlay,
            onShuffle = onShuffle,
        )
    }
}

@Composable
private fun OnlineTrackList(
    tracks: List<RemoteTrack>,
    loading: Boolean,
    error: String?,
    onPlayTrack: (RemoteTrack, List<RemoteTrack>) -> Unit,
    modifier: Modifier,
) {
    LazyColumn(modifier) {
        if (tracks.isEmpty() && !loading) {
            item {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(error ?: "This playlist is empty", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        itemsIndexed(tracks, key = { _, track -> track.sourceId }) { index, track ->
            OnlineTrackRow(
                index = index,
                track = track,
                onClick = { onPlayTrack(track, tracks) },
            )
        }
        if (loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    LoadingIndicator()
                }
            }
        }
    }
}

@Composable
private fun OnlineTrackRow(
    index: Int,
    track: RemoteTrack,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .padding(start = 8.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
            Text((index + 1).toString(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (track.thumbnailUrl != null) {
            ArtworkImage(track.thumbnailUrl, null, Modifier.size(50.dp), InamiArtworkShapes.thumbnail)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.artist.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun ArtistDetailPresentation(
    backdropUri: String?,
    title: String,
    subtitle: String,
    songs: List<Song>,
    favoriteSongIds: Set<Long>,
    onlineSongs: List<RemoteTrack>,
    onlineLoading: Boolean,
    onlineHasMore: Boolean,
    onPlay: () -> Unit,
    onRadio: () -> Unit,
    onSongClick: (Song) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song) -> Unit,
    onOpenLocalSongs: (() -> Unit)?,
    onOnlineSongClick: (RemoteTrack) -> Unit,
    onLoadMoreOnlineSongs: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    selectedSongIds: Set<Long> = emptySet(),
    onNavigateUp: (() -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    onOnlineSongOptions: (RemoteTrack) -> Unit = {},
    onOpenOnlineSongs: (() -> Unit)? = null,
    onlineResolvingIds: Set<String> = emptySet(),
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
            onlineHasMore = onlineHasMore,
            onPlay = onPlay,
            onRadio = onRadio,
            onSongClick = onSongClick,
            onSongSelect = onSongSelect,
            onSongOptions = onSongOptions,
            onOpenLocalSongs = onOpenLocalSongs,
            onOnlineSongClick = onOnlineSongClick,
            onLoadMoreOnlineSongs = onLoadMoreOnlineSongs,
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
    onlineHasMore: Boolean,
    onPlay: () -> Unit,
    onRadio: () -> Unit,
    onSongClick: (Song) -> Unit,
    onSongSelect: (Song) -> Unit,
    onSongOptions: (Song) -> Unit,
    onOpenLocalSongs: (() -> Unit)?,
    onOnlineSongClick: (RemoteTrack) -> Unit,
    onLoadMoreOnlineSongs: () -> Unit,
    contentPadding: PaddingValues,
    selectedSongIds: Set<Long>,
    onNavigateUp: (() -> Unit)?,
    modifier: Modifier,
    footer: (@Composable () -> Unit)? = null,
    onOnlineSongOptions: (RemoteTrack) -> Unit = {},
    onOpenOnlineSongs: (() -> Unit)? = null,
    onlineResolvingIds: Set<String> = emptySet(),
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
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0f to background,
                                0.08f to background.copy(alpha = 0.5f),
                                0.18f to Color.Transparent,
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
            CollectionPlayActions(
                enabled = songs.isNotEmpty() || onlineSongs.isNotEmpty(),
                onPlay = onPlay,
                onShuffle = onRadio,
                secondaryLabel = "Radio",
                secondaryIcon = Icons.Filled.Radio,
                modifier = Modifier.fillMaxWidth().padding(16.dp, 14.dp),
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
        if (onlineSongs.isNotEmpty() || onlineLoading) {
            item(key = "online-header") {
                ArtistSectionHeader(
                    title = "Online songs",
                    onClick = onOpenOnlineSongs?.takeIf { onlineSongs.size > ARTIST_ONLINE_PREVIEW || onlineHasMore },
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
        if (songs.isEmpty() && onlineSongs.isEmpty() && !onlineLoading) item { EmptyCollection(CollectionDetailKind.Album) }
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

private fun formatDuration(durationMs: Long): String {
    val seconds = durationMs / 1_000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

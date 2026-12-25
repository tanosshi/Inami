@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.tanos.inami.feature.library.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.LocalNowPlaying
import com.tanos.inami.designsystem.component.ReorderHandle
import com.tanos.inami.designsystem.component.rememberReorderState
import com.tanos.inami.designsystem.component.reorderableRow
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.feature.library.playlist.CollectionLikeButton
import com.tanos.inami.feature.library.playlist.PosterCollectionHeader
import com.tanos.inami.feature.library.playlist.PosterTopBar
import com.tanos.inami.feature.library.playlist.headerCollapseFraction
import com.tanos.inami.model.CatalogTrack
import com.tanos.inami.model.Song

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
) {
    val height = ButtonDefaults.MediumContainerHeight
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = onPlay,
            enabled = enabled,
            shapes = buttonShapesFor(height),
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
            shapes = buttonShapesFor(height),
            contentPadding = ButtonDefaults.contentPaddingFor(height),
            modifier = Modifier.weight(1f).heightIn(min = height),
        ) {
            Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
            Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
            Text("Shuffle", style = ButtonDefaults.textStyleFor(height))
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

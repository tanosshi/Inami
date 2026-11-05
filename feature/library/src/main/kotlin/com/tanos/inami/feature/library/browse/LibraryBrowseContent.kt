package com.tanos.inami.feature.library.browse

import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.pressScale
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.data.LibraryManagementState
import com.tanos.inami.data.LibraryScanPhase
import com.tanos.inami.model.Album
import com.tanos.inami.model.CollectionLayout
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.YouTubeMusicPlaylist
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.Box
import com.tanos.inami.model.Song
import com.tanos.inami.platform.PathRef

@Composable
fun InamiTracksContent(
    state: UiState<List<Song>>,
    favoriteIds: Set<Long>,
    onSongClick: (Long) -> Unit,
    onFavoriteChange: (Long, Boolean) -> Unit,
    onSongLongClick: ((Song) -> Unit)? = null,
    onSongOptions: ((Song) -> Unit)? = null,
    selectedSongIds: Set<Long> = emptySet(),
    management: LibraryManagementState? = null,
    showManagementBar: Boolean = true,
    onAddFolder: () -> Unit = {},
    onRemoveFolder: (PathRef) -> Unit = {},
    onRescan: () -> Unit = {},
    onShuffle: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    searchQuery: String = "",
    lyricsQuery: String? = null,
    matchedLyrics: Map<Long, List<String>> = emptyMap(),
) {
    Column(modifier) {
        if (management != null && showManagementBar) {
            LibraryManagementBar(management, onAddFolder, onRemoveFolder, onRescan)
        }
        LibraryStateHost(
            state = state,
            emptyMessage = "No tracks yet",
            emptyHint = management?.message ?: "Choose a music folder to add local songs.",
            emptyActionLabel = if (management != null) "Add music folder" else null,
            onEmptyAction = onAddFolder,
            modifier = Modifier.weight(1f),
        ) { songs ->
            Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = contentPadding,
                ) {
                    items(songs, key = Song::id) { song ->
                        val favorite = song.id in favoriteIds
                        SongRow(
                            title = song.title,
                            artist = song.artist,
                            album = song.album,
                            artworkUri = song.artworkUri,
                            onClick = { onSongClick(song.id) },
                            onLongClick = onSongLongClick?.let { callback -> { callback(song) } },
                            selected = song.id in selectedSongIds,
                            searchQuery = searchQuery,
                            lyricsQuery = lyricsQuery,
                            matchedLyrics = matchedLyrics[song.id].orEmpty(),
                            trailing = {
                                if (onSongOptions == null) {
                                    TrackActions(
                                        favorite = favorite,
                                        onFavoriteChange = { onFavoriteChange(song.id, !favorite) },
                                    )
                                } else {
                                    InamiTooltip("Track actions") {
                                        IconButton(onClick = { onSongOptions(song) }, shapes = IconButtonDefaults.shapes()) {
                                            Icon(Icons.Filled.MoreHoriz, contentDescription = "Track actions")
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
                if (onShuffle != null) {
                    FloatingActionButton(
                        onClick = onShuffle,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
                    ) {
                        Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle all tracks")
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackActions(
    favorite: Boolean,
    onFavoriteChange: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        InamiTooltip("Track actions") {
            IconButton(onClick = { expanded = true }, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Filled.MoreHoriz, contentDescription = "Track actions")
            }
        }
        InamiDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            InamiDropdownMenuItem(
                text = if (favorite) "Remove from favourites" else "Add to favourites",
                leadingIcon = {
                    Icon(
                        if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = null,
                    )
                },
                onClick = {
                    expanded = false
                    onFavoriteChange()
                },
            )
        }
    }
}

@Composable
private fun LibraryManagementBar(
    state: LibraryManagementState,
    onAddFolder: () -> Unit,
    onRemoveFolder: (PathRef) -> Unit,
    onRescan: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(bottomStart = 16.dp)
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                when (state.phase) {
                    LibraryScanPhase.SCANNING -> "Indexing ${state.indexedFileCount} / ${state.discoveredFileCount}"
                    LibraryScanPhase.COMPLETE -> "${state.indexedFileCount} tracks indexed"
                    LibraryScanPhase.ERROR -> state.message ?: "Library scan failed"
                    LibraryScanPhase.IDLE -> "${state.roots.size} music folders"
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            FilledTonalButton(onClick = onAddFolder, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Filled.CreateNewFolder, contentDescription = null)
                Text(" Add folder")
            }
            InamiTooltip("Rescan library") {
                IconButton(onClick = onRescan, enabled = state.phase != LibraryScanPhase.SCANNING, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Rescan library")
                }
            }
        }
        if (state.phase == LibraryScanPhase.SCANNING) {
            LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        }
        if (state.roots.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.roots.forEach { root ->
                    InputChip(
                        selected = false,
                        onClick = { onRemoveFolder(root) },
                        label = { Text(root.value, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = {
                            Icon(Icons.Filled.Close, contentDescription = "Remove folder", modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier.widthIn(max = 320.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun InamiAlbumsContent(
    state: UiState<List<Album>>,
    onAlbumClick: (Long) -> Unit,
    onAlbumLongClick: (Album) -> Unit = {},
    sortField: LibrarySortField = LibrarySortField.TITLE,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    sortKey: Any = sortField,
    layout: CollectionLayout = CollectionLayout.GRID,
) {
    LibraryStateHost(state, "No albums yet", modifier) { albums ->
        LibraryCollection(
            layout = layout,
            items = albums,
            itemKey = Album::id,
            labelForItem = { album, index, totalCount -> albumScrollLabel(album, sortField, index, totalCount) },
            sortKey = sortKey,
            contentPadding = contentPadding,
            testTag = "albums_grid",
        ) { album, index ->
            val subtitle = albumSubtitle(album)
            when (layout) {
                CollectionLayout.GRID -> AlbumTile(
                    album = album,
                    onClick = { onAlbumClick(album.id) },
                    onLongClick = { onAlbumLongClick(album) },
                )
                CollectionLayout.COMPACT_GRID -> CaptionedCoverTile(
                    artwork = album.artworkUri,
                    title = album.name,
                    subtitle = album.artistName,
                    circle = false,
                    compact = true,
                    onClick = { onAlbumClick(album.id) },
                    onLongClick = { onAlbumLongClick(album) },
                )
                CollectionLayout.CARDS -> CollectionCard(
                    index = index,
                    count = albums.size,
                    onClick = { onAlbumClick(album.id) },
                    onLongClick = { onAlbumLongClick(album) },
                ) {
                    CardArtwork(album.artworkUri, circle = false)
                    CollectionCardText(album.name, subtitle, Modifier.weight(1f))
                }
                CollectionLayout.LIST -> {
                    val haptic = LocalHapticController.current
                    IconRow(
                        title = album.name,
                        subtitle = subtitle,
                        modifier = Modifier.combinedClickable(
                            onClick = {
                                haptic.microDialPrecision()
                                onAlbumClick(album.id)
                            },
                            onLongClick = {
                                haptic.screenTransition()
                                onAlbumLongClick(album)
                            },
                        ),
                        leadingIcon = {
                            ArtworkImage(
                                model = album.artworkUri,
                                contentDescription = null,
                                shape = InamiArtworkShapes.thumbnail,
                                modifier = Modifier.size(48.dp),
                                crossfade = false,
                            )
                        },
                    )
                }
            }
        }
    }
}

private fun albumSubtitle(album: Album): String = buildString {
    append(album.artistName)
    album.year?.takeIf { it > 0 }?.let { append(" · ").append(it) }
    if (album.trackCount > 0) append(" · ${album.trackCount} ${if (album.trackCount == 1) "song" else "songs"}")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumTile(
    album: Album,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    subtitle: String = album.artistName,
) {
    OverlayCoverTile(
        artwork = album.artworkUri,
        title = album.name,
        subtitle = subtitle,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
    )
}

@Composable
fun InamiArtistsContent(
    state: UiState<List<Artist>>,
    onArtistClick: (Long) -> Unit,
    onArtistLongClick: (Artist) -> Unit = {},
    sortField: LibrarySortField = LibrarySortField.TITLE,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    sortKey: Any = sortField,
    layout: CollectionLayout = CollectionLayout.LIST,
) {
    LibraryStateHost(state, "No artists yet", modifier) { artists ->
        LibraryCollection(
            layout = layout,
            items = artists,
            itemKey = Artist::id,
            labelForItem = { artist, index, totalCount -> artistScrollLabel(artist, sortField, index, totalCount) },
            sortKey = sortKey,
            contentPadding = contentPadding,
        ) { artist, index ->
            val name = com.tanos.inami.model.ArtistCredit.primary(artist.name)
            val personIcon: @Composable () -> Unit = {
                Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.fillMaxSize().padding(12.dp))
            }
            when (layout) {
                CollectionLayout.GRID, CollectionLayout.COMPACT_GRID -> CaptionedCoverTile(
                    artwork = artist.imageUri,
                    title = name,
                    subtitle = if (layout == CollectionLayout.GRID) artistSubtitle(artist) else null,
                    circle = true,
                    compact = layout == CollectionLayout.COMPACT_GRID,
                    onClick = { onArtistClick(artist.id) },
                    onLongClick = { onArtistLongClick(artist) },
                    fallbackIcon = personIcon,
                )
                CollectionLayout.CARDS -> CollectionCard(
                    index = index,
                    count = artists.size,
                    onClick = { onArtistClick(artist.id) },
                    onLongClick = { onArtistLongClick(artist) },
                ) {
                    CardArtwork(artist.imageUri, circle = true, fallbackIcon = personIcon)
                    CollectionCardText(name, artistSubtitle(artist), Modifier.weight(1f))
                }
                CollectionLayout.LIST -> {
                    val haptic = LocalHapticController.current
                    IconRow(
                        title = name,
                        subtitle = artistSubtitle(artist),
                        modifier = Modifier.combinedClickable(
                            onClick = {
                                haptic.microDialPrecision()
                                onArtistClick(artist.id)
                            },
                            onLongClick = {
                                haptic.screenTransition()
                                onArtistLongClick(artist)
                            },
                        ),
                        leadingIcon = {
                            ArtworkImage(
                                model = artist.imageUri,
                                contentDescription = null,
                                shape = CircleShape,
                                modifier = Modifier.size(48.dp),
                                crossfade = false,
                                fallbackIcon = {
                                    Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(48.dp))
                                },
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun InamiPlaylistsContent(
    state: UiState<List<Playlist>>,
    onPlaylistClick: (Long) -> Unit,
    onCreatePlaylist: () -> Unit,
    onPlaylistOptions: ((Long) -> Unit)? = null,
    onlinePlaylists: List<YouTubeMusicPlaylist> = emptyList(),
    onOnlinePlaylistClick: (YouTubeMusicPlaylist) -> Unit = {},
    onOnlinePlaylistOptions: (YouTubeMusicPlaylist) -> Unit = {},
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    Scaffold(
        modifier = modifier,
        floatingActionButton = {
            if (com.tanos.inami.app.LocalBackendUiPolicy.current.playlistEditing) ExtendedFloatingActionButton(
                onClick = onCreatePlaylist,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New playlist") },
                modifier = Modifier.padding(bottom = contentPadding.calculateBottomPadding()),
            )
        },
    ) { innerPadding ->
        val listPadding = PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding(),
        )
        if (state is UiState.Empty && onlinePlaylists.isEmpty()) {
            EmptyState(
                message = "No playlists yet",
                hint = "Collect songs into playlists to find them faster.",
                actionLabel = if (com.tanos.inami.app.LocalBackendUiPolicy.current.playlistEditing) "Create new playlist" else null,
                onAction = onCreatePlaylist,
                modifier = Modifier.padding(innerPadding).fillMaxSize(),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentPadding = listPadding,
            ) {
                if (state is UiState.Content) {
                    val playlists = state.data
                    if (onlinePlaylists.isNotEmpty()) {
                        item("local_header") { PlaylistSectionHeader("Local") }
                    }
                    items(playlists, key = { "local_${it.id}" }) { playlist ->
                        PlaylistRow(
                            playlist = playlist,
                            onClick = { onPlaylistClick(playlist.id) },
                            onLongClick = onPlaylistOptions?.let { callback -> { callback(playlist.id) } },
                        )
                    }
                }
                if (onlinePlaylists.isNotEmpty()) {
                    item("online_header") { PlaylistSectionHeader("YouTube Music") }
                    items(onlinePlaylists, key = { "online_${it.id}" }) { playlist ->
                        YouTubeMusicPlaylistRow(
                            playlist = playlist,
                            onClick = { onOnlinePlaylistClick(playlist) },
                            onLongClick = { onOnlinePlaylistOptions(playlist) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLargeEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun YouTubeMusicPlaylistRow(
    playlist: YouTubeMusicPlaylist,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    ListItem(
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
        headlineContent = { Text(playlist.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(playlist.trackCount?.let { "$it songs" } ?: "YouTube Music")
        },
        leadingContent = {
            if (playlist.thumbnailUrl != null) {
                ArtworkImage(
                    model = playlist.thumbnailUrl,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    shape = InamiArtworkShapes.thumbnail,
                    crossfade = false,
                )
            } else {
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = InamiArtworkShapes.thumbnail,
                    color = if (playlist.isLikedSongs) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (playlist.isLikedSongs) Icons.Filled.Favorite else Icons.Filled.Cloud,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = if (playlist.isLikedSongs) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        trailingContent = {
             Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = "Online playlist", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
    )
}

@Composable
fun InamiFavouritesContent(
    songs: List<Song>,
    albums: List<Album>,
    playlists: List<Playlist>,
    onSongClick: (Long) -> Unit,
    onSongLongClick: ((Song) -> Unit)? = null,
    onSongOptions: ((Song) -> Unit)? = null,
    selectedSongIds: Set<Long> = emptySet(),
    onAlbumClick: (Long) -> Unit,
    onAlbumOptions: ((Long) -> Unit)? = null,
    onPlaylistClick: (Long) -> Unit,
    onPlaylistOptions: ((Long) -> Unit)? = null,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    if (songs.isEmpty() && albums.isEmpty() && playlists.isEmpty()) {
        EmptyState(
            message = "No favourites yet",
            hint = "Like a playlist, album, or song to collect it here.",
            modifier = modifier,
        )
        return
    }
    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        if (playlists.isNotEmpty()) {
            item("playlist_header") { FavouriteSectionHeader("Playlists") }
            items(playlists, key = { "playlist_${it.id}" }) {
                PlaylistRow(
                    playlist = it,
                    onClick = { onPlaylistClick(it.id) },
                    onLongClick = onPlaylistOptions?.let { callback -> { callback(it.id) } },
                )
            }
        }
        if (albums.isNotEmpty()) {
            item("album_header") { FavouriteSectionHeader("Albums") }
            items(albums, key = { "album_${it.id}" }) { album ->
                FavouriteEntityRow(
                    title = album.name,
                    subtitle = album.artistName,
                    artwork = album.artworkUri,
                    onClick = { onAlbumClick(album.id) },
                    onLongClick = onAlbumOptions?.let { callback -> { callback(album.id) } }
                )
            }
        }
        if (songs.isNotEmpty()) {
            item("song_header") { FavouriteSectionHeader("Songs") }
            items(songs, key = { "song_${it.id}" }) { song ->
                SongRow(
                    song.title,
                    song.artist,
                    song.album,
                    song.artworkUri,
                    onClick = { onSongClick(song.id) },
                    onLongClick = onSongLongClick?.let { callback -> { callback(song) } },
                    selected = song.id in selectedSongIds,
                    trailing = onSongOptions?.let { callback ->
                        { IconButton(onClick = { callback(song) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Filled.MoreHoriz, "Track actions") } }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistRow(
    playlist: Playlist, onClick: () -> Unit, onLongClick: (() -> Unit)? = null,
) {
    ListItem(
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
        headlineContent = { Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text("${playlist.trackCount} ${if (playlist.trackCount == 1) "song" else "songs"}")
        },
        leadingContent = { PlaylistLeadingArtwork(playlist) },
        trailingContent = if (playlist.isSmart) {
            { Icon(Icons.Filled.AutoMode, contentDescription = "Smart playlist") }
        } else {
            null
        },
    )
}

@Composable
internal fun PlaylistLeadingArtwork(playlist: Playlist) {
    val artwork = playlist.customArtworkUri ?: playlist.artworkUris.firstOrNull()
    if (artwork != null) {
        ArtworkImage(
            model = artwork,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            shape = InamiArtworkShapes.thumbnail,
            crossfade = false,
        )
    } else {
        Surface(
            modifier = Modifier.size(48.dp),
            shape = InamiArtworkShapes.thumbnail,
            color = if (playlist.isSmart) {
                MaterialTheme.colorScheme.tertiaryContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    if (playlist.isSmart) Icons.Filled.AutoMode else Icons.AutoMirrored.Filled.PlaylistPlay,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
private fun FavouriteSectionHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleLargeEmphasized,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, end = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun FavouriteEntityRow(
    title: String,
    subtitle: String,
    artwork: String?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick ?: {}
        ).padding(
            horizontal = 16.dp,
            vertical = 8.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkImage(artwork, null, Modifier.size(56.dp), InamiArtworkShapes.thumbnail)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun artistSubtitle(artist: Artist): String {
    val albums = "${artist.albumCount} ${if (artist.albumCount == 1) "album" else "albums"}"
    val tracks = "${artist.trackCount} ${if (artist.trackCount == 1) "track" else "tracks"}"
    return "$albums • $tracks"
}

private fun albumScrollLabel(
    album: Album,
    field: LibrarySortField,
    index: Int,
    totalCount: Int,
): String = when (field) {
    LibrarySortField.ARTIST -> bucket(album.artistName)
    LibrarySortField.YEAR -> album.year?.takeIf { it > 0 }?.toString() ?: "?"
    LibrarySortField.TRACK_NUMBER -> "${album.trackCount} tracks"
    LibrarySortField.SHUFFLED, LibrarySortField.USUALLY_PLAYED_NOW -> "${index + 1} / $totalCount"
    else -> bucket(album.name)
}

private fun artistScrollLabel(
    artist: Artist,
    field: LibrarySortField,
    index: Int,
    totalCount: Int,
): String = when (field) {
    LibrarySortField.ALBUM -> "${artist.albumCount} albums"
    LibrarySortField.TRACK_NUMBER -> "${artist.trackCount} tracks"
    LibrarySortField.SHUFFLED, LibrarySortField.USUALLY_PLAYED_NOW -> "${index + 1} / $totalCount"
    else -> bucket(artist.name)
}

private fun bucket(value: String): String = value.trim().firstOrNull()?.uppercase() ?: "#"

package com.tanos.inami.feature.shell.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.library.browse.AlbumTile
import com.tanos.inami.feature.library.browse.SongActionsSheet
import com.tanos.inami.feature.shell.ArtistLibraryViewModel
import com.tanos.inami.feature.shell.LibraryHandoffViewModel
import com.tanos.inami.model.Album
import com.tanos.inami.model.Song
import java.util.Locale

internal enum class ArtistLibraryView {
    TRACKS,
    ALBUMS,
}

internal enum class ArtistAlbumSort {
    YEAR,
    NAME,
}

internal data class ArtistAlbumGroup(
    val album: Album,
    val songs: List<Song>,
)

internal fun artistAlbumGroups(
    songs: List<Song>,
    albums: List<Album>,
    sort: ArtistAlbumSort,
): List<ArtistAlbumGroup> {
    val songsByAlbum = songs.groupBy { it.album.trim().lowercase(Locale.ROOT) }
    val groups = albums.mapNotNull { album ->
        val albumSongs = songsByAlbum[album.name.trim().lowercase(Locale.ROOT)].orEmpty()
        if (albumSongs.isEmpty()) return@mapNotNull null
        ArtistAlbumGroup(
            album = album,
            songs = albumSongs.sortedWith(
                compareBy<Song> { it.trackNumber <= 0 }
                    .thenBy { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
                    .thenBy { it.title.lowercase(Locale.ROOT) },
            ),
        )
    }
    return when (sort) {
        ArtistAlbumSort.YEAR -> groups.sortedWith(
            compareBy<ArtistAlbumGroup> { (it.album.year ?: 0) > 0 }
                .thenBy { it.album.year ?: Int.MIN_VALUE }
                .thenBy { it.album.name.lowercase(Locale.ROOT) },
        )

        ArtistAlbumSort.NAME -> groups.sortedBy { it.album.name.lowercase(Locale.ROOT) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistLibraryScreen(
    artistId: Long,
    artistName: String,
    onNavigateUp: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenProperties: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: ArtistLibraryViewModel = hiltViewModel(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedView by rememberSaveable { mutableStateOf(ArtistLibraryView.TRACKS) }
    var albumSort by rememberSaveable { mutableStateOf(ArtistAlbumSort.YEAR) }
    var sheetSong by remember { mutableStateOf<Song?>(null) }
    var showActions by remember { mutableStateOf(false) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    var showRemoveWarning by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val haptic = LocalHapticController.current
    val groups = remember(state.songs, state.albums, albumSort) {
        artistAlbumGroups(state.songs, state.albums, albumSort)
    }

    LaunchedEffect(artistId) { viewModel.load(artistId) }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = artistName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${state.songs.size} song${if (state.songs.size == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            haptic.quickClick()
                            handoff.shufflePlaylist(state.songs)
                        },
                        enabled = state.songs.isNotEmpty(),
                    ) {
                        Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle all")
                    }
                    IconButton(
                        onClick = {
                            haptic.quickClick()
                            viewModel.toggleAllFavorites()
                        },
                        enabled = state.songs.isNotEmpty(),
                    ) {
                        Icon(
                            imageVector = if (state.allFavorite) {
                                Icons.Filled.Favorite
                            } else {
                                Icons.Filled.FavoriteBorder
                            },
                            contentDescription = if (state.allFavorite) {
                                "Remove all from favorites"
                            } else {
                                "Add all to favorites"
                            },
                        )
                    }
                    IconButton(
                        onClick = {
                            haptic.sectionOpen()
                            showActions = true
                        },
                    ) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Artist song actions")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(bottom = contentPadding.calculateBottomPadding()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 900.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TabRow(
                    selectedTabIndex = selectedView.ordinal,
                    modifier = Modifier.weight(1f),
                ) {
                    ArtistLibraryView.entries.forEach { view ->
                        Tab(
                            selected = selectedView == view,
                            onClick = {
                                haptic.microDialPrecision()
                                selectedView = view
                            },
                            text = {
                                Text(if (view == ArtistLibraryView.TRACKS) "Tracks" else "Albums")
                            },
                        )
                    }
                }
                if (selectedView == ArtistLibraryView.ALBUMS) {
                    IconButton(
                        onClick = {
                            haptic.sectionOpen()
                            showSort = true
                        },
                    ) {
                        Icon(Icons.Filled.Sort, contentDescription = "Sort albums")
                    }
                }
            }
            AnimatedContent(
                targetState = selectedView,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "artist_library_view",
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 900.dp),
            ) { view ->
                when (view) {
                    ArtistLibraryView.TRACKS -> ArtistTracksContent(
                        groups = groups,
                        onPlaySong = { song -> handoff.playPlaylist(state.songs, song.id) },
                        onSongOptions = { sheetSong = it },
                        onOpenAlbum = onOpenAlbum,
                    )

                    ArtistLibraryView.ALBUMS -> ArtistAlbumsContent(
                        groups = groups,
                        onOpenAlbum = onOpenAlbum,
                    )
                }
            }
        }
    }

    sheetSong?.let { song ->
        SongActionsSheet(
            song = song,
            onDismiss = { sheetSong = null },
            onOpenArtist = {},
            onOpenAlbum = onOpenAlbum,
            onOpenProperties = onOpenProperties,
        )
    }
    if (showActions) {
        ModalBottomSheet(onDismissRequest = { showActions = false }) {
            ArtistActionRow("Play all", Icons.Filled.PlayArrow) {
                showActions = false
                handoff.playPlaylist(state.songs)
            }
            ArtistActionRow("Shuffle all", Icons.Filled.Shuffle) {
                showActions = false
                handoff.shufflePlaylist(state.songs)
            }
            ArtistActionRow("Add all to playlist", Icons.Filled.PlaylistAdd) {
                showActions = false
                showPlaylistPicker = true
            }
            ArtistActionRow("Remove all from library", Icons.Filled.DeleteOutline) {
                showActions = false
                showRemoveWarning = true
            }
        }
    }
    if (showPlaylistPicker) {
        ModalBottomSheet(onDismissRequest = { showPlaylistPicker = false }) {
            Text(
                text = "Add all to playlist",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
            if (state.playlists.isEmpty()) {
                Text(
                    text = "No playlists available",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            } else {
                state.playlists.forEach { playlist ->
                    ListItem(
                        headlineContent = { Text(playlist.name) },
                        supportingContent = {
                            Text("${playlist.trackCount} song${if (playlist.trackCount == 1) "" else "s"}")
                        },
                        leadingContent = {
                            Icon(Icons.Filled.PlaylistAdd, contentDescription = null)
                        },
                        modifier = Modifier.combinedClickable(
                            onClick = {
                                showPlaylistPicker = false
                                viewModel.addAllToPlaylist(playlist.id)
                            },
                        ),
                    )
                }
            }
        }
    }
    if (showSort) {
        ModalBottomSheet(onDismissRequest = { showSort = false }) {
            Text(
                text = "Sort albums",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
            ArtistSortRow(
                label = "Release year",
                selected = albumSort == ArtistAlbumSort.YEAR,
            ) {
                albumSort = ArtistAlbumSort.YEAR
                showSort = false
            }
            ArtistSortRow(
                label = "Name",
                selected = albumSort == ArtistAlbumSort.NAME,
            ) {
                albumSort = ArtistAlbumSort.NAME
                showSort = false
            }
        }
    }
    if (showRemoveWarning) {
        AlertDialog(
            onDismissRequest = { showRemoveWarning = false },
            title = { Text("Remove all songs?") },
            text = {
                Text(
                    "All ${state.songs.size} songs by $artistName will move to the recycling bin. You can restore them later.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRemoveWarning = false
                        viewModel.removeAllFromLibrary()
                    },
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveWarning = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ArtistTracksContent(
    groups: List<ArtistAlbumGroup>,
    onPlaySong: (Song) -> Unit,
    onSongOptions: (Song) -> Unit,
    onOpenAlbum: (Long) -> Unit,
) {
    if (groups.isEmpty()) {
        ArtistLibraryEmpty("No local songs for this artist")
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 10.dp),
    ) {
        groups.forEach { group ->
            item(key = "album:${group.album.id}") {
                AlbumGroupHeader(group.album) { onOpenAlbum(group.album.id) }
            }
            items(
                items = group.songs,
                key = Song::id,
            ) { song ->
                ArtistTrackRow(
                    song = song,
                    onClick = { onPlaySong(song) },
                    onOptions = { onSongOptions(song) },
                )
            }
        }
    }
}

@Composable
private fun ArtistAlbumsContent(
    groups: List<ArtistAlbumGroup>,
    onOpenAlbum: (Long) -> Unit,
) {
    if (groups.isEmpty()) {
        ArtistLibraryEmpty("No local albums for this artist")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(
            items = groups,
            key = { it.album.id },
        ) { group ->
            AlbumTile(
                album = group.album,
                subtitle = group.album.year?.takeIf { it > 0 }?.toString() ?: "Unknown",
                onClick = { onOpenAlbum(group.album.id) },
            )
        }
    }
}

@Composable
private fun AlbumGroupHeader(
    album: Album,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                model = album.artworkUri,
                contentDescription = null,
                modifier = Modifier.size(52.dp),
                shape = RoundedCornerShape(12.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = album.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = album.year?.takeIf { it > 0 }?.toString() ?: "Unknown",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.Filled.Album, contentDescription = "Open album")
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArtistTrackRow(
    song: Song,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    ListItem(
        modifier = Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onOptions,
        ),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        leadingContent = {
            Text(
                text = song.trackNumber.takeIf { it > 0 }?.toString() ?: "-",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        headlineContent = {
            Text(
                text = song.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatArtistDuration(song.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IconButton(onClick = onOptions) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Song actions")
                }
            }
        },
    )
}

@Composable
private fun ArtistActionRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(icon, contentDescription = null) },
        modifier = Modifier.combinedClickable(onClick = onClick),
    )
}

@Composable
private fun ArtistSortRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = { if (selected) Text("Selected") },
        leadingContent = { Icon(Icons.Filled.Sort, contentDescription = null) },
        modifier = Modifier.combinedClickable(onClick = onClick),
    )
}

@Composable
private fun ArtistLibraryEmpty(message: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatArtistDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1_000L).coerceAtLeast(0L)
    return "%d:%02d".format(Locale.ROOT, totalSeconds / 60L, totalSeconds % 60L)
}

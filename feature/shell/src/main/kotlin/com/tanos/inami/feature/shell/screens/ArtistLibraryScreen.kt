package com.tanos.inami.feature.shell.screens

import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.platform.LocalDensity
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

// Sections (top-level declarations, file order — search the name):
//   ArtistLibraryView
//   ArtistAlbumSort
//   ArtistAlbumGroup
//   artistAlbumGroups()
//   updatedArtistHeaderOffset()
//   ArtistLibraryScreen()
//   ArtistLibraryHero()
//   ArtistLibraryExpandedHero()
//   ArtistLibraryCompactHero()
//   ArtistLibraryViewSwitcher()
//   ArtistLibraryViewTab()
//   ArtistTracksContent()
//   ArtistAlbumsContent()
//   AlbumGroupHeader()
//   ArtistTrackRow()
//   ArtistActionRow()
//   ArtistSortRow()
//   ArtistLibraryEmpty()
//   buildArtistCollectionSummary()
//   buildAlbumSubtitle()
//   buildArtistTrackDetails()
//   formatArtistDuration()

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

internal fun updatedArtistHeaderOffset(
    currentOffsetPx: Float,
    scrollDeltaPx: Float,
    collapseRangePx: Float,
): Float {
    if (collapseRangePx <= 0f) return 0f
    return (currentOffsetPx + scrollDeltaPx).coerceIn(-collapseRangePx, 0f)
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
    val trackListState = rememberLazyListState()
    val albumGridState = rememberLazyGridState()
    val collapseRangePx = with(LocalDensity.current) { 180.dp.toPx() }
    var trackHeaderOffsetPx by remember { mutableFloatStateOf(0f) }
    var albumHeaderOffsetPx by remember { mutableFloatStateOf(0f) }
    val selectedHeaderOffsetPx = when (selectedView) {
        ArtistLibraryView.TRACKS -> trackHeaderOffsetPx
        ArtistLibraryView.ALBUMS -> albumHeaderOffsetPx
    }
    val collapseProgress = if (collapseRangePx > 0f) {
        (-selectedHeaderOffsetPx / collapseRangePx).coerceIn(0f, 1f)
    } else {
        0f
    }
    val headerScrollConnection = remember(selectedView, collapseRangePx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val currentOffset = when (selectedView) {
                    ArtistLibraryView.TRACKS -> trackHeaderOffsetPx
                    ArtistLibraryView.ALBUMS -> albumHeaderOffsetPx
                }
                val updatedOffset = updatedArtistHeaderOffset(
                    currentOffsetPx = currentOffset,
                    scrollDeltaPx = available.y,
                    collapseRangePx = collapseRangePx,
                )
                when (selectedView) {
                    ArtistLibraryView.TRACKS -> trackHeaderOffsetPx = updatedOffset
                    ArtistLibraryView.ALBUMS -> albumHeaderOffsetPx = updatedOffset
                }
                return Offset(x = 0f, y = updatedOffset - currentOffset)
            }
        }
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
            InamiTopBar(
                title = "Local music",
                onNavigateUp = onNavigateUp,
                navigationLabel = "Back",
                actions = {
                    InamiTooltip("Artist song actions") {
                        IconButton(
                            onClick = {
                                haptic.sectionOpen()
                                showActions = true
                            },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Artist song actions")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(headerScrollConnection)
                .padding(innerPadding)
                .padding(bottom = contentPadding.calculateBottomPadding()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ArtistLibraryHero(
                artistName = com.tanos.inami.model.ArtistCredit.primary(artistName),
                artworkUri = state.songs.firstOrNull { !it.artworkUri.isNullOrBlank() }?.artworkUri,
                songCount = state.songs.size,
                albumCount = groups.size,
                durationMs = state.songs.sumOf(Song::durationMs),
                allFavorite = state.allFavorite,
                actionsEnabled = state.songs.isNotEmpty(),
                collapseProgress = collapseProgress,
                onPlay = {
                    haptic.quickClick()
                    handoff.playPlaylist(state.songs)
                },
                onShuffle = {
                    haptic.quickClick()
                    handoff.shufflePlaylist(state.songs)
                },
                onToggleFavorite = {
                    haptic.quickClick()
                    viewModel.toggleAllFavorites()
                },
            )
            Spacer(Modifier.height(8.dp))
            ArtistLibraryViewSwitcher(
                selectedView = selectedView,
                songCount = state.songs.size,
                albumCount = groups.size,
                onSelect = { view ->
                    haptic.microDialPrecision()
                    selectedView = view
                },
                onSort = {
                    haptic.sectionOpen()
                    showSort = true
                },
            )
            Spacer(Modifier.height(4.dp))
            AnimatedContent(
                targetState = selectedView,
                transitionSpec = InamiMotion.current.crossfade(),
                label = "artist_library_view",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 960.dp),
            ) { view ->
                when (view) {
                    ArtistLibraryView.TRACKS -> ArtistTracksContent(
                        groups = groups,
                        listState = trackListState,
                        onPlaySong = { song -> handoff.playPlaylist(state.songs, song.id) },
                        onSongOptions = { sheetSong = it },
                        onOpenAlbum = onOpenAlbum,
                    )

                    ArtistLibraryView.ALBUMS -> ArtistAlbumsContent(
                        groups = groups,
                        gridState = albumGridState,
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
            onOpenArtist = null,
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
            ArtistActionRow("Add all to playlist", Icons.AutoMirrored.Filled.PlaylistAdd) {
                showActions = false
                viewModel.showPlaylistPicker()
                showPlaylistPicker = true
            }
            if (com.tanos.inami.app.LocalBackendUiPolicy.current.recycleSongs) {
                ArtistActionRow("Remove all from library", Icons.Filled.DeleteOutline) {
                    showActions = false
                    showRemoveWarning = true
                }
            }
        }
    }
    if (showPlaylistPicker) {
        ModalBottomSheet(onDismissRequest = {
            showPlaylistPicker = false
            viewModel.hidePlaylistPicker()
        }) {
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
                            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null)
                        },
                        modifier = Modifier.combinedClickable(
                            onClick = {
                                showPlaylistPicker = false
                                viewModel.hidePlaylistPicker()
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
                    "All ${state.songs.size} songs by $artistName. " +
                        com.tanos.inami.app.deleteOutcomeText(state.songs.size, com.tanos.inami.app.LocalRecycleBinEnabled.current),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRemoveWarning = false
                        viewModel.removeAllFromLibrary()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveWarning = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ArtistLibraryHero(
    artistName: String,
    artworkUri: String?,
    songCount: Int,
    albumCount: Int,
    durationMs: Long,
    allFavorite: Boolean,
    actionsEnabled: Boolean,
    collapseProgress: Float,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val progress = collapseProgress.coerceIn(0f, 1f)
    val expandedAlpha = 1f - progress
    val compactAlpha = progress
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 960.dp)
            .height(lerp(198.dp, 72.dp, progress))
            .padding(horizontal = 12.dp),
        shape = RoundedCornerShape(lerp(28.dp, 22.dp, progress)),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (progress < 1f) {
                ArtistLibraryExpandedHero(
                    artistName = artistName,
                    artworkUri = artworkUri,
                    songCount = songCount,
                    albumCount = albumCount,
                    durationMs = durationMs,
                    allFavorite = allFavorite,
                    actionsEnabled = actionsEnabled && progress < 0.5f,
                    onPlay = onPlay,
                    onShuffle = onShuffle,
                    onToggleFavorite = onToggleFavorite,
                    modifier = Modifier.graphicsLayer { alpha = expandedAlpha },
                )
            }
            if (progress > 0f) {
                ArtistLibraryCompactHero(
                    artistName = artistName,
                    artworkUri = artworkUri,
                    songCount = songCount,
                    albumCount = albumCount,
                    actionsEnabled = actionsEnabled && progress >= 0.5f,
                    onPlay = onPlay,
                    onShuffle = onShuffle,
                    modifier = Modifier.graphicsLayer { alpha = compactAlpha },
                )
            }
        }
    }
}

@Composable
private fun ArtistLibraryExpandedHero(
    artistName: String,
    artworkUri: String?,
    songCount: Int,
    albumCount: Int,
    durationMs: Long,
    allFavorite: Boolean,
    actionsEnabled: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().padding(18.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ArtworkImage(
                model = artworkUri,
                contentDescription = "Artwork for $artistName",
                modifier = Modifier.size(96.dp),
                shape = MaterialTheme.shapes.extraLarge,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = artistName,
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildArtistCollectionSummary(songCount, albumCount, durationMs),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        Row(
            modifier = Modifier.padding(top = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onPlay,
                enabled = actionsEnabled,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.extraLarge,
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Play all")
            }
            Spacer(Modifier.width(10.dp))
            InamiTooltip("Shuffle all") {
                FilledTonalIconButton(
                    onClick = onShuffle,
                    enabled = actionsEnabled,
                    modifier = Modifier.size(48.dp),
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle all")
                }
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalIconButton(
                onClick = onToggleFavorite,
                enabled = actionsEnabled,
                modifier = Modifier.size(48.dp),
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    imageVector = if (allFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (allFavorite) {
                        "Remove all from favorites"
                    } else {
                        "Add all to favorites"
                    },
                )
            }
        }
    }
}

@Composable
private fun ArtistLibraryCompactHero(
    artistName: String,
    artworkUri: String?,
    songCount: Int,
    albumCount: Int,
    actionsEnabled: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ArtworkImage(
            model = artworkUri,
            contentDescription = "Artwork for $artistName",
            modifier = Modifier.size(48.dp),
            shape = MaterialTheme.shapes.large,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artistName,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$songCount ${if (songCount == 1) "song" else "songs"} • " +
                    "$albumCount ${if (albumCount == 1) "album" else "albums"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        InamiTooltip("Play all") {
            FilledTonalIconButton(
                onClick = onPlay,
                enabled = actionsEnabled,
                modifier = Modifier.size(48.dp),
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Play all")
            }
        }
        InamiTooltip("Shuffle all") {
            FilledTonalIconButton(
                onClick = onShuffle,
                enabled = actionsEnabled,
                modifier = Modifier.size(48.dp),
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle all")
            }
        }
    }
}

@Composable
private fun ArtistLibraryViewSwitcher(
    selectedView: ArtistLibraryView,
    songCount: Int,
    albumCount: Int,
    onSelect: (ArtistLibraryView) -> Unit,
    onSort: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 960.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.weight(1f).wrapContentHeight(),
            shape = MaterialTheme.shapes.largeIncreased,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Row(modifier = Modifier.padding(4.dp).height(IntrinsicSize.Min)) {
                ArtistLibraryViewTab(
                    selected = selectedView == ArtistLibraryView.TRACKS,
                    label = "$songCount Songs",
                    icon = Icons.Filled.MusicNote,
                    onClick = { onSelect(ArtistLibraryView.TRACKS) },
                    modifier = Modifier.weight(1f),
                )
                ArtistLibraryViewTab(
                    selected = selectedView == ArtistLibraryView.ALBUMS,
                    label = "$albumCount Albums",
                    icon = Icons.Filled.Album,
                    onClick = { onSelect(ArtistLibraryView.ALBUMS) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        AnimatedVisibility(
            visible = selectedView == ArtistLibraryView.ALBUMS,
            enter = fadeIn(InamiMotion.current.effects()) + expandHorizontally(expandFrom = Alignment.End),
            exit = fadeOut(InamiMotion.current.effects()) + shrinkHorizontally(shrinkTowards = Alignment.End),
            label = "artist_album_sort",
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(8.dp))
                InamiTooltip("Sort albums") {
                    FilledTonalIconButton(onClick = onSort, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort albums")
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistLibraryViewTab(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container by androidx.compose.animation.animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        com.tanos.inami.designsystem.InamiMotion.current.effects(),
        label = "artistLibraryTab",
    )
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.largeIncreased,
        color = container,
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ArtistTracksContent(
    groups: List<ArtistAlbumGroup>,
    listState: LazyListState,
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
        state = listState,
        contentPadding = PaddingValues(top = 6.dp, bottom = 20.dp),
    ) {
        groups.forEach { group ->
            item(key = "album:${group.album.id}") {
                AlbumGroupHeader(
                    album = group.album,
                    songCount = group.songs.size,
                    onClick = { onOpenAlbum(group.album.id) },
                )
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
            item(key = "album-gap:${group.album.id}") {
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun ArtistAlbumsContent(
    groups: List<ArtistAlbumGroup>,
    gridState: LazyGridState,
    onOpenAlbum: (Long) -> Unit,
) {
    if (groups.isEmpty()) {
        ArtistLibraryEmpty("No local albums for this artist")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        state = gridState,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(
            items = groups,
            key = { it.album.id },
        ) { group ->
            AlbumTile(
                album = group.album,
                subtitle = buildAlbumSubtitle(group.album, group.songs.size),
                onClick = { onOpenAlbum(group.album.id) },
            )
        }
    }
}

@Composable
private fun AlbumGroupHeader(
    album: Album,
    songCount: Int,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = MaterialTheme.shapes.largeIncreased,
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
                modifier = Modifier.size(56.dp),
                shape = MaterialTheme.shapes.large,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = album.name,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildAlbumSubtitle(album, songCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Open album",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        ListItem(
            modifier = Modifier.combinedClickable(
                onClick = onClick,
                onLongClick = onOptions,
            ),
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = {
                Surface(
                    modifier = Modifier.size(40.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = song.trackNumber.takeIf { it > 0 }?.toString() ?: "•",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            headlineContent = {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            supportingContent = {
                Text(
                    text = buildArtistTrackDetails(song),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailingContent = {
                InamiTooltip("Song actions") {
                    IconButton(onClick = onOptions, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Song actions")
                    }
                }
            },
        )
    }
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
        leadingContent = { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null) },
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

private fun buildArtistCollectionSummary(
    songCount: Int,
    albumCount: Int,
    durationMs: Long,
): String {
    val songs = "$songCount song${if (songCount == 1) "" else "s"}"
    val albums = "$albumCount album${if (albumCount == 1) "" else "s"}"
    val totalMinutes = (durationMs / 60_000L).coerceAtLeast(0L)
    val duration = if (totalMinutes >= 60L) {
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        if (minutes == 0L) "${hours}h" else "${hours}h ${minutes}m"
    } else {
        "${totalMinutes}m"
    }
    return listOf(songs, albums, duration).joinToString(" • ")
}

private fun buildAlbumSubtitle(album: Album, songCount: Int): String =
    listOfNotNull(
        album.year?.takeIf { it > 0 }?.toString(),
        "$songCount song${if (songCount == 1) "" else "s"}",
    ).joinToString(" • ")

private fun buildArtistTrackDetails(song: Song): String =
    buildList {
        add(formatArtistDuration(song.durationMs))
        song.bitrate?.takeIf { it > 0 }?.let { add("${it / 1_000} kbps") }
        song.genres.firstOrNull()?.takeIf(String::isNotBlank)?.let(::add)
    }.joinToString(" • ")

private fun formatArtistDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1_000L).coerceAtLeast(0L)
    return "%d:%02d".format(Locale.ROOT, totalSeconds / 60L, totalSeconds % 60L)
}

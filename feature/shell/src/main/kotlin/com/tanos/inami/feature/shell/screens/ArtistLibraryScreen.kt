package com.tanos.inami.feature.shell.screens

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.artwork.coverModel
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.LocalNowPlaying
import com.tanos.inami.feature.library.browse.AlbumTile
import com.tanos.inami.feature.library.browse.SongActionsSheet
import com.tanos.inami.feature.library.playlist.PlaylistPickerItem
import com.tanos.inami.feature.library.playlist.PlaylistPickerSheet
import com.tanos.inami.feature.shell.ArtistLibraryUiState
import com.tanos.inami.feature.shell.ArtistLibraryViewModel
import com.tanos.inami.feature.shell.ArtistMusicRow
import com.tanos.inami.feature.shell.ArtistMusicSort
import com.tanos.inami.feature.shell.LibraryHandoffViewModel
import com.tanos.inami.feature.shell.NowPlayingStream
import com.tanos.inami.feature.shell.countOf
import com.tanos.inami.feature.shell.listeningTime
import com.tanos.inami.feature.shell.nav.entryViewModel
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.Song

internal enum class ArtistLibraryView(val label: String) {
    SONGS("Songs"),
    ALBUMS("Albums"),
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
    viewModel: ArtistLibraryViewModel = entryViewModel(),
    handoff: LibraryHandoffViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var view by rememberSaveable { mutableStateOf(ArtistLibraryView.SONGS) }
    var sort by rememberSaveable { mutableStateOf(ArtistMusicSort.NEWEST) }
    var sheetSong by remember { mutableStateOf<Song?>(null) }
    var showActions by remember { mutableStateOf(false) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showRemoveWarning by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val haptic = LocalHapticController.current
    val name = ArtistCredit.primary(artistName)
    val playing = LocalNowPlaying.current
    val nowPlaying = remember(playing) { NowPlayingStream(playing.songId?.toString(), playing.isPlaying) }
    val songsByKey = remember(state.songs) { state.songs.associateBy { it.id.toString() } }
    val albumsByKey = remember(state.albums) { state.albums.associateBy { it.release.key } }
    val columns = with(LocalDensity.current) {
        (LocalWindowInfo.current.containerSize.width.toDp().coerceAtMost(840.dp) / ALBUM_TILE_WIDTH).toInt().coerceIn(2, 5)
    }
    val albumLines = remember(state.albums, columns) { state.albums.chunked(columns) }

    LaunchedEffect(artistId) { viewModel.load(artistId) }
    LaunchedEffect(sort) { viewModel.setSort(sort) }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    ArtistMusicScaffold(
        title = name,
        listState = listState,
        snackbar = snackbar,
        contentPadding = contentPadding,
        onNavigateUp = onNavigateUp,
        modifier = modifier,
        actions = {
            InamiTooltip("Artist song actions") {
                IconButton(
                    onClick = {
                        haptic.sectionOpen()
                        showActions = true
                    },
                    enabled = state.songs.isNotEmpty(),
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Artist song actions")
                }
            }
        },
    ) {
        item(key = "hero", contentType = "hero") {
            ArtistMusicHero(
                name = name,
                summary = state.summary(),
                artwork = state.artist?.imageUri?.takeIf(String::isNotBlank)
                    ?: state.albums.firstNotNullOfOrNull { it.album.artworkUri },
                enabled = state.songs.isNotEmpty(),
                onPlay = { handoff.playPlaylist(state.songs) },
                onShuffle = { handoff.shufflePlaylist(state.songs) },
                trailing = {
                    FavoriteAllButton(state.allFavorite, state.songs.isNotEmpty()) {
                        haptic.quickClick()
                        viewModel.toggleAllFavorites()
                    }
                },
            )
        }
        when {
            !state.loaded -> item(key = "skeleton", contentType = "state") { ArtistMusicSkeleton() }
            state.songs.isEmpty() -> item(key = "empty", contentType = "state") {
                InamiEmptyState(
                    message = "No local songs for this artist",
                    compact = true,
                    modifier = Modifier.padding(vertical = 32.dp),
                )
            }
            else -> {
                stickyHeader(key = "toolbar", contentType = "toolbar") {
                    ArtistMusicToolbar(
                        options = ArtistLibraryView.entries,
                        selected = view,
                        label = ArtistLibraryView::label,
                        onSelect = { view = it },
                        sort = state.sort,
                        onSort = { sort = it },
                    )
                }
                when (view) {
                    ArtistLibraryView.SONGS -> items(state.rows, key = ArtistMusicRow::key, contentType = { it::class }) { row ->
                        ArtistMusicRowItem(
                            row = row,
                            headerAction = ReleaseHeaderAction.OPEN,
                            nowPlaying = nowPlaying,
                            resolving = emptySet(),
                            onRelease = { release -> albumsByKey[release.key]?.albumId?.let(onOpenAlbum) },
                            onPlayRelease = { release ->
                                handoff.playPlaylist(release.songs.orEmpty().mapNotNull { songsByKey[it.key] })
                            },
                            onRetryRelease = {},
                            onSong = { song -> songsByKey[song.key]?.let { handoff.playPlaylist(state.songs, it.id) } },
                            onSongOptions = { song -> sheetSong = songsByKey[song.key] },
                        )
                    }
                    ArtistLibraryView.ALBUMS -> items(
                        albumLines,
                        key = { line -> "albums:${line.first().release.key}" },
                        contentType = { "albums" },
                    ) { line ->
                        val motion = InamiMotion.current
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .animateItem(motion.effects(), motion.spatial(), motion.effects())
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                        ) {
                            line.forEach { item ->
                                AlbumTile(
                                    album = item.album,
                                    subtitle = listOfNotNull(
                                        item.album.year?.toString(),
                                        countOf(item.album.trackCount, "song"),
                                    ).joinToString(" · "),
                                    onClick = {
                                        haptic.quickClick()
                                        if (item.albumId != null) {
                                            onOpenAlbum(item.albumId)
                                        } else {
                                            handoff.playPlaylist(item.release.songs.orEmpty().mapNotNull { songsByKey[it.key] })
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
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
        val closePicker = {
            showPlaylistPicker = false
            viewModel.hidePlaylistPicker()
        }
        PlaylistPickerSheet(
            items = state.playlists.map { playlist ->
                PlaylistPickerItem(
                    id = playlist.id.toString(),
                    title = playlist.name,
                    supportingText = countOf(playlist.trackCount, "song"),
                    artworkUri = playlist.coverModel,
                )
            },
            onSelect = { item ->
                haptic.successPulse()
                viewModel.addAllToPlaylist(item.id.toLong())
                closePicker()
            },
            onDismiss = closePicker,
        )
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FavoriteAllButton(checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val label = if (checked) "Remove all from favorites" else "Add all to favorites"
    InamiTooltip(label) {
        FilledTonalIconToggleButton(
            checked = checked,
            onCheckedChange = { onToggle() },
            enabled = enabled,
            shapes = IconButtonDefaults.toggleableShapes(),
            modifier = Modifier.size(56.dp),
        ) {
            Icon(if (checked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, contentDescription = label)
        }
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

private fun ArtistLibraryUiState.summary(): String = if (!loaded) "Loading local music" else listOfNotNull(
    countOf(albums.size, "album"),
    countOf(songs.size, "song"),
    listeningTime(durationMs),
).joinToString(" · ")

private val ALBUM_TILE_WIDTH = 180.dp

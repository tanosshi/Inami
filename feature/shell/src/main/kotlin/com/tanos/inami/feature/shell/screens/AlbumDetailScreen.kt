package com.tanos.inami.feature.shell.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.countOf
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.library.browse.FavouritesViewModel
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.SongActionsSheet
import com.tanos.inami.feature.library.detail.CollectionDetailKind
import com.tanos.inami.feature.library.detail.CollectionDetailPresentation
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.shell.AlbumMissingViewModel
import com.tanos.inami.feature.shell.LibraryHandoffViewModel
import com.tanos.inami.feature.shell.nav.AlbumDetail
import com.tanos.inami.feature.shell.nav.EntryFlowCache
import com.tanos.inami.feature.shell.nav.entryViewModel
import com.tanos.inami.model.CatalogTrack
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource

@Composable
fun AlbumDetailScreen(
    key: AlbumDetail,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onNavigateUp: (() -> Unit)? = null,
    onOpenArtist: (Long) -> Unit = {},
    onOpenAlbumArtist: ((artistId: Long?, name: String) -> Unit)? = null,
    onOpenProperties: (Long) -> Unit = {},
    onOpenOnlineProperties: (RemoteTrack) -> Unit = {},
    handoff: LibraryHandoffViewModel = hiltViewModel(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    missingViewModel: AlbumMissingViewModel = entryViewModel(),
    favouritesViewModel: FavouritesViewModel = hiltViewModel(),
    flowCache: EntryFlowCache = entryViewModel(),
) {
    val albumId = key.albumId.toLongOrNull()
    val favoriteAlbumIds by favouritesViewModel.favoriteAlbumIds.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var sheetSong by remember { mutableStateOf<Song?>(null) }
    var missingSheetTrack by remember { mutableStateOf<CatalogTrack?>(null) }
    val albumsState by libraryViewModel.albums.collectAsStateWithLifecycle()
    val tracksFlow = remember(albumId, libraryViewModel, flowCache) {
        flowCache.stateOf("albumTracks:$albumId", UiState.Loading) {
            albumId?.let(libraryViewModel::observeAlbumTracks)
                ?: kotlinx.coroutines.flow.flowOf<UiState<List<Song>>>(UiState.Empty)
        }
    }
    val tracksState by tracksFlow.collectAsStateWithLifecycle()
    val album = albumId?.let { id -> (albumsState as? UiState.Content)?.data?.firstOrNull { it.matchesId(id) } }
    val canonicalAlbumId = album?.id ?: albumId
    val tracks = (tracksState as? UiState.Content)?.data.orEmpty()
    val songs = remember(tracks, album?.name) { com.tanos.inami.feature.shell.albumPageSongs(tracks, album?.name) }
    val missingState by missingViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(album?.artistName, album?.name, songs) {
        val current = album ?: return@LaunchedEffect
        missingViewModel.load(current.artistName, current.name, songs.map { it.title })
    }
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(missingState.message) {
        val message = missingState.message ?: return@LaunchedEffect
        missingViewModel.consumeMessage()
        snackbarHostState.showSnackbar(message)
    }

    val libraryDisplay by libraryViewModel.libraryDisplay.collectAsStateWithLifecycle()

    Box(modifier.fillMaxSize()) {
        val display = libraryDisplay
        if (display == null) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        } else CollectionDetailPresentation(
                kind = CollectionDetailKind.Album,
                poster = display.playlistScreenStyle == com.tanos.inami.model.PlaylistScreenStyle.POSTER,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                artworkUri = album?.artworkUri,
                title = album?.name ?: "Album",
                artist = album?.artistName?.takeIf { it.isNotBlank() },
                onOpenArtist = album?.takeIf { it.artistName.isNotBlank() }?.let { current ->
                    onOpenAlbumArtist?.let { open -> { open(current.artistId, current.artistName) } }
                },
                metadata = listOfNotNull(
                    album?.year?.takeIf { it > 0 }?.toString(),
                    countOf(songs.size, "song"),
                ).joinToString(" • "),
                onPlay = { canonicalAlbumId?.let(handoff::playAlbum) },
                onShuffle = { canonicalAlbumId?.let(handoff::shuffleAlbum) },
                liked = canonicalAlbumId != null && canonicalAlbumId in favoriteAlbumIds,
                onToggleLiked = { canonicalAlbumId?.let(favouritesViewModel::toggleAlbum) },
                songs = songs,
                onSongClick = { handoff.playSong(it.id) },
                onSongSelect = { sheetSong = it },
                onSongOptions = { sheetSong = it },
                onNavigateUp = onNavigateUp,
                missingSongs = missingState.tracks,
                missingSongsLoading = missingState.isLoading,
                missingSongLoadingKeys = missingState.resolvingTrackKeys,
                onMissingSongClick = missingViewModel::play,
                onMissingSongOptions = { missingSheetTrack = it },
                footer = album?.takeIf { it.artistName.isNotBlank() && it.name.isNotBlank() }?.let { current ->
                    { com.tanos.inami.feature.library.lastfm.LastFmAlbumCard(artist = current.artistName, album = current.name) }
                },
            )
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = contentPadding.calculateBottomPadding() + 16.dp),
        )
    }
    sheetSong?.let { song ->
        SongActionsSheet(
            song = song,
            onDismiss = { sheetSong = null },
            onOpenArtist = onOpenArtist,
            onOpenAlbum = null,
            onOpenProperties = onOpenProperties,
        )
    }
    missingSheetTrack?.let { track ->
        MissingSongActionsSheet(
            track = track,
            artworkUri = album?.artworkUri,
            onDismiss = { missingSheetTrack = null },
            onPlay = { missingViewModel.play(track) },
            onPlayNext = { missingViewModel.playNext(track) },
            onDownload = { missingViewModel.download(track) },
            onShowProperties = { missingViewModel.showProperties(track, onOpenOnlineProperties) },
            onShare = { missingViewModel.share(track) { copySongUrl(context, it) } },
        )
    }
}

private data class MissingSongAction(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val run: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MissingSongActionsSheet(
    track: CatalogTrack,
    artworkUri: String?,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onDownload: () -> Unit,
    onShowProperties: () -> Unit,
    onShare: () -> Unit,
) {
    val haptic = LocalHapticController.current
    LaunchedEffect(Unit) { haptic.accordionUnfold() }
    val actions = listOf(
        MissingSongAction("Play", Icons.Filled.PlayArrow, onPlay),
        MissingSongAction("Play next", Icons.AutoMirrored.Filled.QueueMusic, onPlayNext),
        MissingSongAction("Download", Icons.Filled.Download, onDownload),
        MissingSongAction("Show properties", Icons.Filled.Info, onShowProperties),
        MissingSongAction("Share", Icons.Filled.Share, onShare),
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(artworkUri, null, Modifier.size(58.dp))
                Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track.artist,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                InamiTooltip("Close") {
                    IconButton(onClick = onDismiss, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Filled.Close, contentDescription = "Close")
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            actions.forEach { action ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            haptic.quickClick()
                            onDismiss()
                            action.run()
                        }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(action.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

private fun copySongUrl(context: android.content.Context, url: String) {
    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
        as android.content.ClipboardManager
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Song URL", url))
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) return
    android.widget.Toast.makeText(
        context,
        "Song URL copied to clipboard",
        android.widget.Toast.LENGTH_SHORT,
    ).show()
}

@Composable
private fun DetailHero(
    artworkUri: String?,
    circularArt: Boolean,
    title: String,
    subtitle: String,
    playLabel: String,
    playEnabled: Boolean,
    onPlay: () -> Unit,
    songs: List<Song>,
    onSongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    listHeading: String? = null,
    onNavigateUp: (() -> Unit)? = null,
) {
    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (onNavigateUp != null) {
                    InamiTooltip("Back", modifier = Modifier.align(Alignment.Start)) {
                        IconButton(onClick = onNavigateUp, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                }
                ArtworkImage(
                    model = artworkUri,
                    contentDescription = null,
                    modifier = Modifier.size(220.dp),
                    shape = if (circularArt) CircleShape else InamiArtworkShapes.tile,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 16.dp),
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Button(
                    onClick = onPlay,
                    enabled = playEnabled,
                    shape = cardShapes.extraLarge,
                    modifier = Modifier.padding(top = 16.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(text = playLabel, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        if (listHeading != null && songs.isNotEmpty()) {
            item {
                Text(
                    text = listHeading,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        items(songs, key = { it.id }) { song ->
            ListItem(
                onClick = { onSongClick(song.id) },
                modifier = Modifier.animateItem(
                    fadeInSpec = InamiMotion.current.effects(),
                    placementSpec = InamiMotion.current.spatial(),
                    fadeOutSpec = InamiMotion.current.effects(),
                ),
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                supportingContent = {
                    Text(
                        text = song.artist,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                leadingContent = {
                    ArtworkImage(
                        model = song.artworkUri,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        shape = InamiArtworkShapes.compact,
                    )
                },
            ) {
                Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (songs.isEmpty()) {
            item {
                Text(
                    text = "No tracks indexed for this entry yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    }
}

internal fun Long.asTrackDuration(): String {
    val totalSeconds = this / 1_000
    return "${totalSeconds / 60}:${(totalSeconds % 60).toString().padStart(2, '0')}"
}

@Composable
fun DetailPlaceholder(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = "Select an item",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun DetailHeroPreview() {
    val songs = listOf(
        Song(1L, "Moonlight Sunrise", "TWICE", "Ready to Be", 180_000L, sourceUri = "", source = SongSource.LOCAL),
        Song(2L, "Ditto", "NewJeans", "OMG", 186_000L, sourceUri = "", source = SongSource.LOCAL)
    )
    InamiTheme {
        DetailHero(
            artworkUri = null,
            circularArt = false,
            title = "Sample Album",
            subtitle = "TWICE • 2023 • 2 tracks",
            playLabel = "Play album",
            playEnabled = true,
            onPlay = {},
            songs = songs,
            onSongClick = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun DetailPlaceholderPreview() {
    InamiTheme {
        DetailPlaceholder()
    }
}

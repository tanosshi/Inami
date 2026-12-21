package com.tanos.inami.feature.shell.screens

import com.tanos.inami.designsystem.artwork.coverModel

import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.material3.ContainedLoadingIndicator
import com.tanos.inami.designsystem.InamiMotion
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tanos.inami.feature.shell.nav.entryViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.playlist.PlaylistPickerItem
import com.tanos.inami.feature.library.playlist.PlaylistPickerSheet
import com.tanos.inami.feature.library.playlist.PlaylistViewModel
import com.tanos.inami.feature.shell.ArtistDetailViewModel
import com.tanos.inami.feature.shell.nav.ArtistOnlineSongs
import com.tanos.inami.feature.streaming.download.DownloadsViewModel
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ArtistOnlineSongsScreen(
    key: ArtistOnlineSongs,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenSongProperties: (RemoteTrack) -> Unit = {},
    viewModel: ArtistDetailViewModel = entryViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val snackbar = remember { SnackbarHostState() }
    var sourceFilter by rememberSaveable { mutableStateOf<StreamSource?>(null) }
    var optionsFor by remember { mutableStateOf<RemoteTrack?>(null) }
    LaunchedEffect(key.artistName) { viewModel.load(key.artistName, limit = FULL_PAGE) }
    LaunchedEffect(state.settingsLoaded, state.artistScreensEnabled) {
        if (state.settingsLoaded && !state.artistScreensEnabled) onNavigateUp()
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }
    if (!state.settingsLoaded || !state.artistScreensEnabled) return

    val name = state.displayName ?: key.artistName
    val sources = remember(state.songs) { state.songs.map { it.backend.family() }.distinct() }
    val shown = remember(state.songs, sourceFilter) {
        sourceFilter?.let { filter -> state.songs.filter { it.backend.family() == filter } } ?: state.songs
    }
    val listState = rememberLazyListState()
    val nearEnd by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            info.totalItemsCount > 0 && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - LOAD_AHEAD
        }
    }
    LaunchedEffect(nearEnd, state.hasMoreSongs, state.isLoading) {
        if (nearEnd && state.hasMoreSongs && !state.isLoading) viewModel.loadMoreOnlineSongs()
    }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = contentPadding.calculateBottomPadding())) },
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                subtitle = {
                    Text(
                        when {
                            state.songs.isEmpty() && state.isLoading -> "Finding online songs…"
                            state.songs.size == 1 -> "1 online song"
                            else -> "${state.songs.size} online songs"
                        },
                        maxLines = 1,
                    )
                },
                navigationIcon = {
                    InamiTooltip("Back") {
                        IconButton(onClick = onNavigateUp, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(key = "hero") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    ArtworkImage(
                        model = state.imageUrl ?: state.songs.firstOrNull()?.thumbnailUrl,
                        contentDescription = null,
                        modifier = Modifier.size(88.dp),
                        shape = MaterialShapes.Cookie9Sided.toShape(),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                haptic.successPulse()
                                viewModel.playAll(emptyList())
                            },
                            enabled = state.songs.isNotEmpty(),
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Text("  Play all")
                        }
                        FilledTonalButton(
                            onClick = {
                                haptic.successPulse()
                                viewModel.playAll(emptyList(), shuffle = true)
                            },
                            enabled = state.songs.isNotEmpty(),
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Text("  Shuffle")
                        }
                    }
                }
            }
            if (sources.size > 1) {
                item(key = "sources") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 12.dp),
                    ) {
                        item {
                            FilterChip(
                                selected = sourceFilter == null,
                                onClick = { haptic.pillTabSwitch(); sourceFilter = null },
                                label = { Text("All") },
                                shape = MaterialTheme.shapes.extraLargeIncreased,
                            )
                        }
                        items(sources) { source ->
                            FilterChip(
                                selected = sourceFilter == source,
                                onClick = { haptic.pillTabSwitch(); sourceFilter = source },
                                label = { Text(source.label()) },
                                shape = MaterialTheme.shapes.extraLargeIncreased,
                            )
                        }
                    }
                }
            }
            when {
                shown.isEmpty() && state.isLoading -> items(SKELETON_ROWS, key = { "skeleton-$it" }) { index ->
                    OnlineSongSkeleton(first = index == 0, last = index == SKELETON_ROWS - 1)
                }
                shown.isEmpty() -> item(key = "empty") {
                    InamiEmptyState(
                        message = "No online songs found",
                        icon = Icons.Filled.CloudOff,
                        actionLabel = "Search again",
                        onAction = { viewModel.load(key.artistName, limit = FULL_PAGE + 1) },
                        compact = true,
                        modifier = Modifier.padding(vertical = 32.dp),
                    )
                }
                else -> itemsIndexed(shown, key = { _, track -> "online:${track.backend}:${track.sourceId}" }) { index, track ->
                    OnlineSongListRow(
                        position = index + 1,
                        track = track,
                        first = index == 0,
                        last = index == shown.lastIndex,
                        resolving = track.sourceId in state.resolvingIds,
                        onClick = {
                            haptic.quickClick()
                            viewModel.play(track)
                        },
                        onOptions = {
                            haptic.accordionUnfold()
                            optionsFor = track
                        },
                        modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                    )
                }
            }
            if (shown.isNotEmpty() && state.isLoading) {
                item(key = "loading-more") {
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                }
            }
        }
    }
    optionsFor?.let { track ->
        OnlineTrackActionsSheet(
            track = track,
            onDismiss = { optionsFor = null },
            onPlay = { viewModel.play(track) },
            onEnqueue = { viewModel.enqueue(track) },
            onOpenProperties = { onOpenSongProperties(track) },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OnlineSongListRow(
    position: Int,
    track: RemoteTrack,
    first: Boolean,
    last: Boolean,
    resolving: Boolean,
    onClick: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val top = if (first) OUTER_CORNER else INNER_CORNER
    val bottom = if (last) OUTER_CORNER else INNER_CORNER
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .combinedClickable(role = Role.Button, enabled = !resolving, onClick = onClick, onLongClick = onOptions)
            .semantics(mergeDescendants = true) { contentDescription = "${track.title} by ${track.artist.orEmpty()}" }
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            position.toString(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 2.dp),
        )
        Box(contentAlignment = Alignment.Center) {
            ArtworkImage(track.thumbnailUrl, null, Modifier.size(52.dp), MaterialTheme.shapes.medium)
            androidx.compose.animation.AnimatedVisibility(visible = resolving, enter = fadeIn(InamiMotion.current.effects()), exit = fadeOut(InamiMotion.current.effects())) {
                Box(
                    Modifier.size(52.dp),
                    contentAlignment = Alignment.Center,
                ) { ContainedLoadingIndicator(modifier = Modifier.size(40.dp)) }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    track.artist?.takeIf(String::isNotBlank),
                    track.durationMs.takeIf { it > 0 }?.let(::formatOnlineDuration),
                    track.backend.family().label(),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        InamiTooltip("More actions for ${track.title}") {
            IconButton(onClick = onOptions, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More actions for ${track.title}")
            }
        }
    }
}

@Composable
private fun OnlineSongSkeleton(first: Boolean, last: Boolean) {
    val top = if (first) OUTER_CORNER else INNER_CORNER
    val bottom = if (last) OUTER_CORNER else INNER_CORNER
    Box(
        Modifier
            .fillMaxWidth()
            .height(68.dp)
            .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OnlineTrackActionsSheet(
    track: RemoteTrack,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onEnqueue: () -> Unit,
    onOpenProperties: () -> Unit,
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
    downloadsViewModel: DownloadsViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    val playlists by playlistViewModel.playlists.collectAsStateWithLifecycle()
    val downloads by downloadsViewModel.uiState.collectAsStateWithLifecycle()
    var choosingPlaylist by remember(track.sourceId) { mutableStateOf(false) }
    var pendingFormat by remember { mutableStateOf<DownloadFormat?>(null) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        val format = pendingFormat
        pendingFormat = null
        if (uri != null && format != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            downloadsViewModel.downloadToFolder(track = track, format = format, folderUri = uri.toString())
            onDismiss()
        }
    }
    val startDownload = { format: DownloadFormat ->
        haptic.successPulse()
        if (downloads.downloadTreeUri.isNullOrBlank()) {
            pendingFormat = format
        } else {
            downloadsViewModel.download(track, format)
            onDismiss()
        }
    }

    if (choosingPlaylist) {
        val items = (playlists as? UiState.Content)?.data.orEmpty().filterNot { it.isSmart }.map { playlist ->
            PlaylistPickerItem(
                id = playlist.id.toString(),
                title = playlist.name,
                supportingText = "${playlist.trackCount} songs",
                artworkUri = playlist.coverModel,
            )
        }
        PlaylistPickerSheet(
            items = items,
            onSelect = { item ->
                playlistViewModel.addOnlineTrackToPlaylist(item.id.toLong(), track)
                haptic.successPulse()
                onDismiss()
            },
            onDismiss = onDismiss,
        )
        return
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                ArtworkImage(track.thumbnailUrl, null, Modifier.size(56.dp), MaterialTheme.shapes.large)
                Column(Modifier.padding(start = 16.dp).weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(track.artist?.takeIf(String::isNotBlank), track.backend.family().label()).joinToString(" · "),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            OnlineActionRow(Icons.Filled.PlayArrow, "Play") { onPlay(); onDismiss() }
            if (track.backend != StreamSource.SOULSEEK) {
                OnlineActionRow(Icons.AutoMirrored.Filled.QueueMusic, "Add to queue") {
                    haptic.successPulse()
                    onEnqueue()
                    onDismiss()
                }
            }
            OnlineActionRow(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") { choosingPlaylist = true }
            if (track.backend == StreamSource.SOULSEEK) {
                OnlineActionRow(Icons.Filled.Download, "Download FLAC") { startDownload(DownloadFormat.FLAC) }
            } else {
                OnlineActionRow(Icons.Filled.Download, "Download MP3") { startDownload(DownloadFormat.MP3) }
            }
            OnlineActionRow(Icons.Filled.Info, "Song properties") { onOpenProperties(); onDismiss() }
        }
    }
    if (pendingFormat != null) {
        AlertDialog(
            onDismissRequest = { pendingFormat = null },
            title = { Text("Choose a download folder") },
            text = { Text("Select where songs downloaded from online sources should be saved.") },
            confirmButton = {
                TextButton(onClick = { folderPicker.launch(null) }, shapes = ButtonDefaults.shapes()) { Text("Choose folder") }
            },
            dismissButton = {
                TextButton(onClick = { pendingFormat = null }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun OnlineActionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

private fun StreamSource.family(): StreamSource = when (this) {
    StreamSource.SOUNDCLOUD, StreamSource.SOULSEEK -> this
    else -> StreamSource.NEWPIPE
}

private fun StreamSource.label(): String = when (this) {
    StreamSource.SOUNDCLOUD -> "SoundCloud"
    StreamSource.SOULSEEK -> "Soulseek"
    else -> "YouTube"
}

private fun formatOnlineDuration(durationMs: Long): String {
    val seconds = durationMs / 1_000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

private const val FULL_PAGE = 50
private const val LOAD_AHEAD = 4
private const val SKELETON_ROWS = 8
private val OUTER_CORNER = 20.dp
private val INNER_CORNER = 4.dp

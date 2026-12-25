package com.tanos.inami.feature.shell.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.downloadFolderPickerStart
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.artwork.coverModel
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiErrorState
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.feature.library.playlist.PlaylistPickerItem
import com.tanos.inami.feature.library.playlist.PlaylistPickerSheet
import com.tanos.inami.feature.library.playlist.PlaylistViewModel
import com.tanos.inami.feature.shell.ArtistDiscographyUiState
import com.tanos.inami.feature.shell.ArtistDiscographyViewModel
import com.tanos.inami.feature.shell.ArtistMusicRow
import com.tanos.inami.feature.shell.ArtistMusicSort
import com.tanos.inami.feature.shell.ArtistPlayRequest
import com.tanos.inami.feature.shell.ArtistReleaseFilter
import com.tanos.inami.feature.shell.countOf
import com.tanos.inami.feature.shell.family
import com.tanos.inami.feature.shell.nav.ArtistOnlineSongs
import com.tanos.inami.feature.shell.nav.entryViewModel
import com.tanos.inami.feature.shell.sourceLabel
import com.tanos.inami.feature.streaming.download.DownloadsViewModel
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource

/** An artist's online music: albums, EPs and singles with all their songs, then what belongs to no release. */
@Composable
fun ArtistOnlineSongsScreen(
    key: ArtistOnlineSongs,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onOpenSongProperties: (RemoteTrack) -> Unit = {},
    viewModel: ArtistDiscographyViewModel = entryViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val music by viewModel.discography.collectAsStateWithLifecycle()
    val nowPlaying by viewModel.nowPlaying.collectAsStateWithLifecycle()
    val preparing by viewModel.preparing.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var filter by rememberSaveable { mutableStateOf(ArtistReleaseFilter.ALL) }
    var sort by rememberSaveable { mutableStateOf(ArtistMusicSort.NEWEST) }
    var optionsFor by remember { mutableStateOf<Pair<String, RemoteTrack>?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(key.artistName) { viewModel.open(key.artistName) }
    LaunchedEffect(filter) { viewModel.setFilter(filter) }
    LaunchedEffect(sort) { viewModel.setSort(sort) }
    LaunchedEffect(state.settingsLoaded, state.artistScreensEnabled) {
        if (state.settingsLoaded && !state.artistScreensEnabled) onNavigateUp()
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapNotNull { (it.key as? String)?.releaseId() } }
            .collect(viewModel::showReleases)
    }
    if (!state.settingsLoaded || !state.artistScreensEnabled) return

    val name = state.displayName ?: key.artistName
    val searching = music.isLoading || state.isLoading
    ArtistMusicScaffold(
        title = name,
        listState = listState,
        snackbar = snackbar,
        contentPadding = contentPadding,
        onNavigateUp = onNavigateUp,
        modifier = modifier,
    ) {
        item(key = "hero", contentType = "hero") {
            ArtistMusicHero(
                name = name,
                summary = music.summary(searching),
                artwork = key.imageUrl ?: state.imageUrl ?: music.imageUrl ?: state.songs.firstOrNull()?.thumbnailUrl,
                enabled = music.rows.isNotEmpty(),
                preparing = preparing,
                onPlay = { viewModel.playShown(ArtistPlayRequest.PLAY) },
                onShuffle = { viewModel.playShown(ArtistPlayRequest.SHUFFLE) },
                leadingActions = {
                    ArtistLikeButton(
                        names = listOf(name, key.artistName),
                        imageUrl = key.imageUrl ?: state.imageUrl ?: music.imageUrl,
                    )
                },
            )
        }
        if (music.releaseCount > 0) {
            stickyHeader(key = "toolbar", contentType = "toolbar") {
                ArtistMusicToolbar(
                    options = music.filters,
                    selected = music.filter,
                    label = ArtistReleaseFilter::label,
                    onSelect = { filter = it },
                    sort = music.sort,
                    onSort = { sort = it },
                )
            }
        }
        when {
            music.failed -> item(key = "catalog-error", contentType = "state") {
                InamiErrorState(
                    message = "Couldn't load albums and singles",
                    actionLabel = "Try again",
                    onAction = viewModel::retry,
                    compact = true,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
            music.failedReleases > 0 && !music.isLoadingSongs -> item(key = "release-errors", contentType = "state") {
                val motion = InamiMotion.current
                FailedReleases(
                    count = music.failedReleases,
                    onRetry = viewModel::retryFailedReleases,
                    modifier = Modifier.animateItem(motion.effects(), motion.spatial(), motion.effects()),
                )
            }
        }
        items(music.rows, key = ArtistMusicRow::key, contentType = { it::class }) { row ->
            ArtistMusicRowItem(
                row = row,
                headerAction = ReleaseHeaderAction.TOGGLE,
                nowPlaying = nowPlaying,
                resolving = state.resolvingIds,
                onRelease = { viewModel.toggleRelease(it.key) },
                onPlayRelease = { viewModel.playRelease(it.key) },
                onRetryRelease = { viewModel.retryRelease(it.key) },
                onSong = { viewModel.playSong(it.key) },
                onSongOptions = { song -> optionsFor = viewModel.trackFor(song.key)?.let { song.key to it } },
            )
        }
        when {
            music.rows.isEmpty() && searching -> item(key = "skeleton", contentType = "state") { ArtistMusicSkeleton() }
            music.rows.isEmpty() && !music.failed -> item(key = "empty", contentType = "state") {
                InamiEmptyState(
                    message = "No online songs found",
                    icon = Icons.Filled.CloudOff,
                    actionLabel = "Search again",
                    onAction = viewModel::retry,
                    compact = true,
                    modifier = Modifier.padding(vertical = 32.dp),
                )
            }
            state.isLoading && music.filter == ArtistReleaseFilter.ALL -> item(key = "searching", contentType = "state") {
                Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { SearchingIndicator() }
            }
        }
    }
    optionsFor?.let { (songKey, track) ->
        OnlineTrackActionsSheet(
            track = track,
            onDismiss = { optionsFor = null },
            onPlay = { viewModel.playSong(songKey) },
            onEnqueue = { viewModel.enqueue(track) },
            onOpenProperties = { onOpenSongProperties(track) },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchingIndicator() = LoadingIndicator()

@Composable
private fun FailedReleases(count: Int, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticController.current
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Couldn't load the songs of ${countOf(count, "release")}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(onClick = { haptic.quickClick(); onRetry() }, shapes = ButtonDefaults.shapes()) { Text("Try again") }
    }
}

private fun ArtistDiscographyUiState.summary(searching: Boolean): String = when {
    releaseCount == 0 && songCount == 0 -> if (searching) "Finding online music" else "No online music"
    releaseCount == 0 -> countOf(songCount, "song")
    isLoadingSongs -> "Loading $settledReleases of ${countOf(releaseCount, "release")}"
    else -> "${countOf(releaseCount, "release")} · ${countOf(songCount, "song")}"
}

private fun String.releaseId(): String? = when {
    startsWith("release:") -> removePrefix("release:")
    else -> null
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
    var choosingFolder by remember { mutableStateOf(false) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        choosingFolder = false
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            downloadsViewModel.downloadToFolder(track = track, folderUri = uri.toString())
            onDismiss()
        }
    }
    val startDownload = {
        haptic.successPulse()
        if (!downloads.folderReady) {
            choosingFolder = true
        } else {
            downloadsViewModel.download(track)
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
                ArtworkImage(track.thumbnailUrl, null, Modifier.size(56.dp), InamiArtworkShapes.tile)
                Column(Modifier.padding(start = 16.dp).weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(track.artist?.takeIf(String::isNotBlank), track.backend.family().sourceLabel()).joinToString(" · "),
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
            OnlineActionRow(Icons.Filled.Download, "Download") { startDownload() }
            OnlineActionRow(Icons.Filled.Info, "Song properties") { onOpenProperties(); onDismiss() }
        }
    }
    if (choosingFolder) {
        AlertDialog(
            onDismissRequest = { choosingFolder = false },
            title = { Text("Choose a download folder") },
            text = { Text("Select where songs downloaded from online sources should be saved.") },
            confirmButton = {
                TextButton(onClick = { folderPicker.launch(downloadFolderPickerStart(downloads.downloadTreeUri)) }, shapes = ButtonDefaults.shapes()) { Text("Choose folder") }
            },
            dismissButton = {
                TextButton(onClick = { choosingFolder = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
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

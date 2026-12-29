package com.tanos.inami.feature.library.playlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.library.browse.FavouritesViewModel
import com.tanos.inami.model.OnlineService
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SpotifyPlaylistLink

@Composable
internal fun PlaylistHeader(
    choice: (@Composable (enabled: Boolean) -> Unit)?,
    source: OnlineService?,
    playlist: Playlist,
    pinId: String,
    artworkModel: String?,
    tracks: List<Song>,
    onlineTracks: List<RemoteTrack>,
    onlineTrackCount: Int,
    selectionActive: Boolean,
    fastScrollDragging: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onAddMusic: () -> Unit,
    onDelete: () -> Unit,
    onShowImportLog: () -> Unit,
    onChangeCover: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onOpenCrossSync: (() -> Unit)? = null,
    offline: PlaylistOfflineUi? = null,
    onKeepOffline: ((Boolean) -> Unit)? = null,
    onlinePlaylistCanDelete: Boolean = false,
    isOnlineOnly: Boolean = false,
    onlinePlaylistInLibrary: Boolean? = null,
    onlinePlaylistLibraryUpdating: Boolean = false,
    onToggleOnlinePlaylistLibrary: () -> Unit = {},
    onShowResolveLogs: () -> Unit = {},
    hasResolveLogs: Boolean = false,
    spotifyLink: SpotifyPlaylistLink? = null,
    spotifySyncProgress: Float? = null,
    order: PlaylistOrderUi? = null,
    favouritesViewModel: FavouritesViewModel = hiltViewModel(),
    pinsViewModel: PlaylistPinsViewModel = hiltViewModel(),
) {
    val pins by pinsViewModel.pins.collectAsStateWithLifecycle()
    val favoritePlaylistIds by favouritesViewModel.favoritePlaylistIds.collectAsStateWithLifecycle()
    val liked = playlist.id in favoritePlaylistIds
    var showActionsSheet by remember { mutableStateOf(false) }
    val totalTracks = tracks.size + onlineTrackCount
    val durationMs = remember(tracks, onlineTracks) {
        tracks.sumOf { it.durationMs.coerceAtLeast(0L) } + onlineTracks.sumOf { it.durationMs.coerceAtLeast(0L) }
    }
    val ui = PlaylistHeaderUi(
        title = playlist.name,
        artwork = artworkModel,
        trackCount = totalTracks,
        durationMs = durationMs,
        liked = liked,
        enabled = !selectionActive,
        fastScrollDragging = fastScrollDragging,
        onlineInLibrary = onlinePlaylistInLibrary,
        onlineLibraryUpdating = onlinePlaylistLibraryUpdating,
        owner = spotifyLink?.owner,
        sourceName = if (spotifyLink != null) OnlineService.SPOTIFY.label else source?.label,
        sourceSongCount = spotifyLink?.totalSongs,
        sourceProgress = spotifySyncProgress,
    )
    val actions = remember(playlist.id, onPlay, onShuffle, onAddMusic, onToggleOnlinePlaylistLibrary) {
        PlaylistHeaderActions(
            onPlay = onPlay,
            onShuffle = onShuffle,
            onToggleLike = { favouritesViewModel.togglePlaylist(playlist.id) },
            onAddMusic = onAddMusic,
            onMore = { showActionsSheet = true },
            onToggleOnlineLibrary = onToggleOnlinePlaylistLibrary,
        )
    }
    Column {
        StyledPlaylistHeader(ui, actions)
        choice?.invoke(!selectionActive)
        if (order != null && totalTracks > 1) {
            PlaylistSortRow(
                sort = order.sort,
                onSort = order.onSort,
                enabled = !selectionActive,
                modifier = Modifier
                    .fadeWhileFastScrolling(fastScrollDragging)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 12.dp),
            )
        }
    }
    if (showActionsSheet) {
        val download = offline?.menuChoice?.takeIf { onKeepOffline != null && offline.total > 0 }
        val onDownloadChoice: (PlaylistDownloadChoice) -> Unit = { onKeepOffline?.invoke(it.startsDownloads) }
        val pin = PlaylistPinAction(pinned = pins.isPinned(pinId), onToggle = { pinsViewModel.toggle(pinId) })
        if (isOnlineOnly) {
            OnlinePlaylistActionsSheet(
                pin = pin,
                title = playlist.name,
                songCount = totalTracks,
                artworkModel = ui.artwork,
                download = download,
                crossSyncEnabled = onOpenCrossSync != null,
                deleteAvailable = onlinePlaylistCanDelete,
                onPlay = onPlay,
                onShuffle = onShuffle,
                onDownload = onDownloadChoice,
                onCrossSync = { onOpenCrossSync?.invoke() },
                onShare = onShare,
                onDelete = onDelete,
                onDismiss = { showActionsSheet = false },
            )
        } else {
            PlaylistActionsSheet(
                pin = pin,
                // Same cover as the header, including matched online rows the stored playlist leaves out.
                playlist = playlist.copy(trackCount = totalTracks, customArtworkUri = ui.artwork),
                download = download,
                onDownload = onDownloadChoice,
                crossSyncEnabled = onOpenCrossSync != null,
                onPlay = onPlay,
                onShuffle = onShuffle,
                onRename = onRename,
                onChangeCover = onChangeCover,
                onCrossSync = { onOpenCrossSync?.invoke() },
                onShare = onShare,
                onDelete = onDelete,
                onDismiss = { showActionsSheet = false },
            )
        }
    }
}

@Composable
internal fun PlaylistLoadError(message: String, onRetry: (() -> Unit)?) {
    val haptic = LocalHapticController.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Couldn't load this playlist", style = MaterialTheme.typography.titleMediumEmphasized)
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (onRetry != null) {
            FilledTonalButton(
                onClick = {
                    haptic.quickClick()
                    onRetry()
                },
                shapes = ButtonDefaults.shapes(),
            ) { Text("Try again") }
        }
    }
}

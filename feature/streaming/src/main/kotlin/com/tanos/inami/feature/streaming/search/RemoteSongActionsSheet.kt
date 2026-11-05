@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tanos.inami.feature.streaming.search

import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.model.visibleTextOrNull
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.designsystem.LocalHapticController

@Composable
fun RemoteSongActionsSheet(
    track: RemoteTrack,
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onAddToQueue: () -> Unit,
    onDownload: (DownloadFormat) -> Unit,
    onDownloadAndAddToPlaylist: (Long) -> Unit,
) {
    var choosingPlaylist by remember(track.backend, track.sourceId) { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        if (choosingPlaylist) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
                Text("Download and add to playlist", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(24.dp, 12.dp))
                if (playlists.isEmpty()) {
                    InamiEmptyState(message = "No playlists yet", icon = Icons.AutoMirrored.Outlined.QueueMusic, hint = "Create one from the Playlists tab.", compact = true, modifier = Modifier.padding(24.dp, 28.dp))
                } else {
                    LazyColumn {
                        items(playlists, key = Playlist::id) { playlist ->
                            ActionRow(
                                icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                                label = playlist.name,
                                onClick = { onDownloadAndAddToPlaylist(playlist.id); onDismiss() },
                            )
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ArtworkImage(track.thumbnailUrl, null, Modifier.size(52.dp))
                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                        Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(track.artist?.visibleTextOrNull() ?: "Unknown artist", color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                HorizontalDivider()
                ActionRow(Icons.AutoMirrored.Filled.QueueMusic, "Add to queue") { onAddToQueue(); onDismiss() }
                ActionRow(Icons.AutoMirrored.Filled.PlaylistAdd, "Download and add to playlist") { choosingPlaylist = true }
                if (track.backend == StreamSource.NEWPIPE) {
                    ActionRow(Icons.Filled.Download, "Download MP3") { onDownload(DownloadFormat.MP3); onDismiss() }
                }
                if (track.backend == StreamSource.SOULSEEK) {
                    ActionRow(Icons.Filled.Download, "Download FLAC") { onDownload(DownloadFormat.FLAC); onDismiss() }
                }
            }
        }
    }
}

@Composable
private fun ActionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = { haptic.quickClick(); onClick() }).padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

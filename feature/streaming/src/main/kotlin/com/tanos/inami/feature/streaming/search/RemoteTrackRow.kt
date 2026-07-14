package com.tanos.inami.feature.streaming.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource

@Composable
fun RemoteTrackRow(
    track: RemoteTrack,
    isResolving: Boolean,
    isLiked: Boolean = false,
    isDownloaded: Boolean = false,
    onPlay: () -> Unit,
    onEnqueue: () -> Unit,
    onDownload: (DownloadFormat) -> Unit,
    modifier: Modifier = Modifier,
    showBackendBadge: Boolean = false,
    searchQuery: String = "",
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isSoulseek = track.backend == StreamSource.SOULSEEK
    val streamable = !isSoulseek

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = !isResolving, onClick = onPlay)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .semantics { contentDescription = "${track.title} by ${track.artist ?: "Unknown artist"}" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            ArtworkImage(
                model = track.thumbnailUrl,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(8.dp),
            )
            if (isResolving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = highlightSearchMatch(track.title, searchQuery),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TrackStatusIcons(isLiked = isLiked, isDownloaded = isDownloaded)
                Text(
                    text = highlightSearchMatch(
                        listOfNotNull(track.artist, track.durationMs.takeIf { it > 0 }?.formatDuration())
                            .joinToString(" · ")
                            .ifBlank { "Unknown artist" },
                        searchQuery,
                    ),
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showBackendBadge) {
                    BackendBadge(track.backend)
                }
            }
        }

        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "More actions for ${track.title}",
                )
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                if (streamable) {
                    DropdownMenuItem(
                        text = { Text("Add to queue") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null) },
                        onClick = { menuExpanded = false; onEnqueue() },
                    )
                    DropdownMenuItem(
                        text = { Text("Download MP3") },
                        leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                        onClick = { menuExpanded = false; onDownload(DownloadFormat.MP3) },
                    )
                    DropdownMenuItem(
                        text = { Text("Download FLAC") },
                        leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                        onClick = { menuExpanded = false; onDownload(DownloadFormat.FLAC) },
                    )
                } else {
                    DropdownMenuItem(
                        text = { Text("Stream now") },
                        leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                        onClick = { menuExpanded = false; onPlay() },
                    )
                    DropdownMenuItem(
                        text = { Text("Download from Soulseek") },
                        leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                        onClick = { menuExpanded = false; onDownload(DownloadFormat.FLAC) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun TrackStatusIcons(
    isLiked: Boolean,
    isDownloaded: Boolean,
) {
    if (isLiked) {
        Icon(
            imageVector = Icons.Filled.Favorite,
            contentDescription = "Liked",
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.error,
        )
    }
    if (isDownloaded) {
        Icon(
            imageVector = Icons.Filled.DownloadDone,
            contentDescription = "Downloaded",
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun BackendBadge(backend: StreamSource) {
    val label = when (backend) {
        StreamSource.YT_DLP -> "yt-dlp"
        StreamSource.NEWPIPE -> "NewPipe"
        StreamSource.SOUNDCLOUD -> "SoundCloud"
        StreamSource.SOULSEEK -> "Soulseek"
    }
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}

internal fun Long.formatDuration(): String {
    val totalSeconds = this / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

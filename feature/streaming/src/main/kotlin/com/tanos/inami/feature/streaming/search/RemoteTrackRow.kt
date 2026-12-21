package com.tanos.inami.feature.streaming.search

import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SoulseekSearchItem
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
    searchQuery: String = "",
    /** Opens the full song sheet for a streamable track; null keeps the compact menu. */
    onShowOptions: (() -> Unit)? = null,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    val play = {
        haptic.quickClick()
        onPlay()
    }
    val download = { format: DownloadFormat ->
        haptic.successPulse()
        onDownload(format)
    }
    val isSoulseek = track.backend == StreamSource.SOULSEEK
    val streamable = !isSoulseek
    val showOptions = onShowOptions?.takeIf { streamable }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = !isResolving, onClick = play)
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
                shape = MaterialTheme.shapes.small,
            )
            if (isResolving) {
                LoadingIndicator(
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            val highlight = SpanStyle(color = MaterialTheme.colorScheme.primary)
            val title = remember(track.title, searchQuery, highlight) {
                highlightSearchMatch(track.title, searchQuery, highlight)
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TrackStatusIcons(isLiked = isLiked, isDownloaded = isDownloaded)
                val subtitle = remember(track.artist, track.durationMs, track.soulseekItem) {
                    listOfNotNull(
                        track.artist?.let(ArtistCredit::billedAct)?.takeIf(String::isNotBlank) ?: "Unknown artist",
                        track.durationMs.takeIf { it > 0 }?.formatDuration(),
                        track.soulseekItem?.let(::soulseekPeerDetails),
                    ).joinToString(" · ")
                }
                val highlightedSubtitle = remember(subtitle, searchQuery, highlight) {
                    highlightSearchMatch(subtitle, searchQuery, highlight)
                }
                Text(
                    text = highlightedSubtitle,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Box {
            InamiTooltip("More actions for ${track.title}") {
                IconButton(onClick = { if (showOptions != null) showOptions() else menuExpanded = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "More actions for ${track.title}",
                    )
                }
            }
            InamiDropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                if (streamable) {
                    InamiDropdownMenuItem(
                        text = "Add to queue",
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            haptic.quickClick()
                            onEnqueue()
                        },
                    )
                    InamiDropdownMenuItem(
                        text = "Download MP3",
                        leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                        onClick = { menuExpanded = false; download(DownloadFormat.MP3) },
                    )
                    InamiDropdownMenuItem(
                        text = "Download FLAC",
                        leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                        onClick = { menuExpanded = false; download(DownloadFormat.FLAC) },
                    )
                } else {
                    InamiDropdownMenuItem(
                        text = "Stream now",
                        leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                        onClick = { menuExpanded = false; play() },
                    )
                    InamiDropdownMenuItem(
                        text = "Download from Soulseek",
                        leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                        onClick = { menuExpanded = false; download(DownloadFormat.FLAC) },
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

internal fun soulseekPeerDetails(item: SoulseekSearchItem): String = buildList {
    item.fileName.substringAfterLast('.', "").takeIf { it.length in 2..4 }?.let { add(it.uppercase()) }
    item.bitrateKbps?.let { add("$it kbps") }
    if (item.sizeBytes > 0) add(item.sizeBytes.formatBytes())
    if (item.uploadSpeedBytesPerSecond > 0) add("${item.uploadSpeedBytesPerSecond.formatBytes()}/s")
    if (item.freeUploadSlot) add("free slot") else if (item.queueLength > 0) add("queue ${item.queueLength}")
    add(item.username)
}.joinToString(" · ")

private fun Long.formatBytes(): String {
    val kb = this / 1024
    if (kb < 1024) return "$kb KB"
    val mb = kb / 1024.0
    return if (mb < 1024) "%.1f MB".format(mb) else "%.1f GB".format(mb / 1024)
}

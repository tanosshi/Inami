package com.tanos.inami.feature.library.playlist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song

internal data class SongSheetActions(
    val onPlaySongNext: (Song) -> Unit,
    val onPlayOnlineNext: (RemoteTrack) -> Unit,
    val onRecycleSong: (Long) -> Unit,
    /** Saves online songs in the preferred format; null when this version can't download. */
    val onDownload: ((List<RemoteTrack>) -> Unit)?,
    val onGoToArtist: (credit: String) -> Unit,
    val onGoToAlbum: (Song) -> Unit,
    val onSongProperties: (Long) -> Unit,
    val onOnlineProperties: (RemoteTrack) -> Unit,
)

internal data class SheetOption(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val action: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SongOptionsSheet(
    title: String,
    subtitle: String?,
    tertiary: String?,
    artworkModel: Any?,
    options: List<SheetOption>,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(
                    model = artworkModel,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    shape = InamiArtworkShapes.thumbnail,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    subtitle?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    tertiary?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
            options.forEach { option ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            option.action()
                            onDismiss()
                        }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        option.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(option.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

internal fun sharePlaylistSelection(
    context: android.content.Context,
    songs: List<Song>,
    onlineTracks: List<RemoteTrack>,
) {
    if (songs.isEmpty() && onlineTracks.isEmpty()) return
    runCatching {
        val intent = if (onlineTracks.isEmpty()) {
            android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE).apply {
                type = "audio/*"
                putParcelableArrayListExtra(
                    android.content.Intent.EXTRA_STREAM,
                    ArrayList(songs.map { android.net.Uri.parse(it.sourceUri) }),
                )
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(
                    android.content.Intent.EXTRA_TEXT,
                    buildString {
                        songs.forEach { appendLine("${it.artist} - ${it.title}") }
                        onlineTracks.forEach { appendLine("${it.title}: ${it.sourceUrl}") }
                    }.trim(),
                )
            }
        }
        context.startActivity(android.content.Intent.createChooser(intent, "Share songs"))
    }
}

internal fun shareSongFile(context: android.content.Context, song: Song) {
    runCatching {
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri.parse(song.sourceUri))
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(android.content.Intent.createChooser(intent, song.title))
    }
}

internal fun shareOnlineTrack(context: android.content.Context, track: RemoteTrack) {
    runCatching {
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, "${track.title} — ${track.sourceUrl}")
        }
        context.startActivity(android.content.Intent.createChooser(intent, track.title))
    }
}

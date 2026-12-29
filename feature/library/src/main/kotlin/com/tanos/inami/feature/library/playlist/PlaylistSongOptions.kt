package com.tanos.inami.feature.library.playlist

import androidx.compose.runtime.Composable
import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiActionSheet
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.SheetAction
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song

internal data class SongSheetActions(
    val onPlaySongNext: (Song) -> Unit,
    val onPlayOnlineNext: (RemoteTrack) -> Unit,
    /** Moves the song to the recycling bin; the callback says whether that worked. */
    val onRecycleSong: (Song, (Boolean) -> Unit) -> Unit,
    val onForceDeleteSong: (Song) -> Unit,
    /** Saves online songs in the preferred format; null when this version can't download. */
    val onDownload: ((List<RemoteTrack>) -> Unit)?,
    val onGoToArtist: (credit: String) -> Unit,
    val onGoToAlbum: (Song) -> Unit,
    val onSongProperties: (Long) -> Unit,
    val onOnlineProperties: (RemoteTrack) -> Unit,
)

/** The menu of one row of a playlist. */
@Composable
internal fun SongOptionsSheet(
    title: String,
    subtitle: String?,
    artworkModel: Any?,
    primary: List<SheetAction>,
    groups: List<List<SheetAction>>,
    onDismiss: () -> Unit,
    status: String? = null,
    statusIsError: Boolean = false,
) = InamiActionSheet(
    title = title,
    subtitle = subtitle,
    detail = status,
    detailIsError = statusIsError,
    primary = primary,
    groups = groups,
    onDismiss = onDismiss,
    artwork = { ArtworkImage(artworkModel, null, it, shape = InamiArtworkShapes.thumbnail) },
)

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

fun shareOnlineTrack(context: android.content.Context, track: RemoteTrack) {
    // A song on the user's own server has no link that works for anyone else.
    val link = track.sourceUrl.takeUnless(MusicServerUris::isServer)
    runCatching {
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                android.content.Intent.EXTRA_TEXT,
                listOfNotNull(track.title, link).joinToString(" — "),
            )
        }
        context.startActivity(android.content.Intent.createChooser(intent, track.title))
    }
}

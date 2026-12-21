package com.tanos.inami.feature.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.tanos.inami.feature.library.browse.SongActionsSheet
import com.tanos.inami.feature.streaming.search.RemoteTrackOptions
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.onlineSongId
import com.tanos.inami.model.onlineTrackKey

/** The library's song sheet for an online search result, with search's own play, queue and download. */
@Composable
internal fun SearchTrackOptionsSheet(
    options: RemoteTrackOptions,
    onOpenArtistByName: (String) -> Unit,
) {
    val track = options.track
    val song = remember(track) { track.toSearchSong() }
    // "A, B, C" credits resolve to the billed act, as the result row shows it.
    val artist = remember(track.artist) { track.artist?.let(ArtistCredit::billedAct)?.takeIf(String::isNotBlank) }
    SongActionsSheet(
        song = song,
        onDismiss = options.onDismiss,
        onOpenArtist = artist?.let { name -> { _: Long -> onOpenArtistByName(name) } },
        onOpenAlbum = null,
        onOpenProperties = null,
        onPlay = options.onPlay,
        onOpenArtistByName = artist?.let { name -> { _: String -> onOpenArtistByName(name) } },
        onAddToQueue = options.onEnqueue,
        onDownloadAs = options.onDownload,
    )
}

private fun RemoteTrack.toSearchSong(): Song {
    val credit = artist.orEmpty()
    return Song(
        id = onlineSongId(onlineTrackKey(title, credit)),
        title = title,
        artist = credit,
        album = album.orEmpty(),
        durationMs = durationMs,
        artworkUri = thumbnailUrl,
        sourceUri = sourceUrl,
        source = SongSource.STREAM,
        streamSourceUrl = sourceUrl,
        streamSourceBackend = backend,
    )
}

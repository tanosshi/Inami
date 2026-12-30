package com.tanos.inami.feature.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.feature.library.browse.SongActionsSheet
import com.tanos.inami.feature.shell.nav.onlineProperties
import com.tanos.inami.feature.streaming.search.RemoteTrackOptions
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.onlineSongId
import com.tanos.inami.model.onlineTrackKey

/** The library's song sheet for an online search result, with search's own play, queue and download. */
@Composable
internal fun SearchTrackOptionsSheet(
    options: RemoteTrackOptions,
    onOpen: (NavKey) -> Unit,
    onOpenArtistByName: (String) -> Unit,
) {
    val track = options.track
    val song = remember(track) { track.toSearchSong() }
    SongActionsSheet(
        song = song,
        onDismiss = options.onDismiss,
        onOpenArtist = {},
        onOpenAlbum = null,
        onOpenProperties = null,
        onPlay = options.onPlay,
        onOpenArtistByName = onOpenArtistByName,
        onOpenOnlineProperties = { onOpen(it.onlineProperties()) },
        onAddToQueue = options.onEnqueue,
        onDownload = options.onDownload,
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

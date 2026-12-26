package com.tanos.inami.feature.library.playlist

import androidx.compose.ui.text.font.FontWeight

internal fun playlistTrackFontWeight(isCurrent: Boolean): FontWeight =
    if (isCurrent) FontWeight.Bold else FontWeight.Normal

/** False while [servers] hasn't been read. */
internal fun com.tanos.inami.model.RemoteTrack.isOnRemovedServer(servers: List<com.tanos.inami.model.MusicServer>?): Boolean =
    com.tanos.inami.common.MusicServerUris.isOnRemovedServer(sourceUrl, servers?.map { it.id })

internal fun onlineTrackPlaybackSongId(track: com.tanos.inami.model.RemoteTrack): Long =
    track.sourceId.hashCode().toLong()

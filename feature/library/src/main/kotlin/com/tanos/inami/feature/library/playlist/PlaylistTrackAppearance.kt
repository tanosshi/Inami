package com.tanos.inami.feature.library.playlist

import androidx.compose.ui.text.font.FontWeight

internal fun playlistTrackFontWeight(isCurrent: Boolean): FontWeight =
    if (isCurrent) FontWeight.Bold else FontWeight.Normal

internal fun onlineTrackPlaybackSongId(track: com.tanos.inami.model.RemoteTrack): Long =
    track.sourceId.hashCode().toLong()

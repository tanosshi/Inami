package com.tanos.inami.feature.profile

import com.tanos.inami.model.LastFmRecentTrack

internal fun recentTrackStableKey(track: LastFmRecentTrack): String =
    listOf(
        track.playedAtEpochSec?.toString() ?: "now",
        track.artist,
        track.name,
        track.album.orEmpty(),
    ).joinToString("|")

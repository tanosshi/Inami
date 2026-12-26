package com.tanos.inami.model

/**
 * Which playlists the user pinned and when each was last played. A key is a playlist's id on this phone, or its online
 * id without the "VL" YouTube Music sometimes puts in front.
 */
data class PlaylistShelf(
    /** In the order they were pinned, so a new pin never moves the ones above it. */
    val pins: List<String> = emptyList(),
    /** Epoch seconds. */
    val lastPlayedSec: Map<String, Long> = emptyMap(),
)

fun playlistShelfKey(onlineId: String): String = onlineId.removePrefix("VL")

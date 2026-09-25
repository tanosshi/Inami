package com.tanos.inami.remote.backend.playhere

/**
 * How Play here finds audio (D3, D8). [priority] is the user's order, never changed silently; with
 * [fallback] off only the first available source is tried and its own error is shown.
 */
data class PlayHereSettings(
    val priority: List<PlaybackSource> = RemotePlaybackSourceResolver.DEFAULT_PRIORITY,
    val fallback: Boolean = true,
    val reportPlays: Boolean = true,
    /** Saved copies play and can be made (D5); off leaves existing files until they're cleared. */
    val savedAudio: Boolean = true,
)

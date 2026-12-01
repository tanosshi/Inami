package com.tanos.inami.model

/** One public Spotify playlist as read from Spotify's web surface, ready to be matched onto playable tracks. */
data class SpotifyPlaylistSnapshot(
    val id: String,
    val title: String,
    val owner: String?,
    val description: String?,
    val coverUrl: String?,
    val totalTracks: Int,
    val tracks: List<SpotifyImportTrack>,
    /** Songs Spotify listed but would not render, so the import cannot silently look complete. */
    val skippedTracks: Int = 0,
)

data class SpotifyImportTrack(
    val uri: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
)

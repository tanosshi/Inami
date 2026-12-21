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

/** Header details of a public Spotify playlist, read without its song list for quick previews. */
data class SpotifyPlaylistSummary(
    val id: String,
    val title: String,
    val owner: String?,
    val description: String?,
    val coverUrl: String?,
    val totalTracks: Int?,
)

/** The library playlist a Spotify playlist was matched into, and how much of it was found. */
data class SpotifyPlaylistLink(
    val spotifyPlaylistId: String,
    val localPlaylistId: Long,
    val owner: String?,
    val totalSongs: Int,
    val matchedSongs: Int,
    val matchedTrackUris: Set<String>,
    val syncedAtSec: Long,
)

data class SpotifyImportTrack(
    val uri: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
)

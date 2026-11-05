package com.tanos.inami.model

data class Playlist(
    val id: Long,
    val name: String,
    val createdAtSec: Long,
    val isSmart: Boolean = false,
    val trackCount: Int = 0,
    val artworkUris: List<String> = emptyList(),
    val customArtworkUri: String? = null,
    val importLog: PlaylistImportLog? = null,
    /** Part of [trackCount] that is online entries (streamed, resolved or still downloading), not songs on this device. */
    val onlineTrackCount: Int = 0,
    /** Most frequent artists among the songs on this device, most frequent first. */
    val leadArtists: List<String> = emptyList(),
    /** Distinct artists among the songs on this device. */
    val artistCount: Int = 0,
)

/** "Ed Sheeran, Rick Astley and more", "A and B", "A", or null when no artist is known. */
fun Playlist.artistSummary(): String? = when {
    leadArtists.isEmpty() -> null
    artistCount > leadArtists.size -> leadArtists.joinToString(", ") + " and more"
    leadArtists.size == 2 -> "${leadArtists[0]} and ${leadArtists[1]}"
    else -> leadArtists.joinToString(", ")
}

/** "12 songs", or "2 on device · 12 online" when a playlist mixes both. */
fun Playlist.songCountLabel(): String {
    val online = onlineTrackCount.coerceIn(0, trackCount)
    val onDevice = trackCount - online
    return when {
        online == 0 -> if (trackCount == 1) "1 song" else "$trackCount songs"
        onDevice == 0 -> if (online == 1) "1 online song" else "$online online songs"
        else -> "$onDevice on device · $online online"
    }
}

data class PlaylistImportLog(
    val sourceName: String,
    val importedAtSec: Long,
    val items: List<PlaylistImportItem>,
) {
    val added: List<PlaylistImportItem> get() = items.filter { it.matchedSongId != null }
    val notFound: List<PlaylistImportItem> get() = items.filter { it.matchedSongId == null }
}

data class PlaylistImportItem(
    val sourceEntry: String,
    val matchedSongId: Long? = null,
    val matchedTitle: String? = null,
    val matchedArtist: String? = null,
    val matchScore: Double? = null,
)

data class PlaylistTrack(
    val playlistId: Long,
    val songId: Long,
    val position: Int,
)

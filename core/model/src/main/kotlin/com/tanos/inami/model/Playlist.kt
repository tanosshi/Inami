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
)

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

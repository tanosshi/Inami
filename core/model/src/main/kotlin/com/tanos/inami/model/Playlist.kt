package com.tanos.inami.model

data class Playlist(
    val id: Long,
    val name: String,
    val createdAtSec: Long,
    val isSmart: Boolean = false,
    val trackCount: Int = 0,
    val artworkUris: List<String> = emptyList(),
)

data class PlaylistTrack(
    val playlistId: Long,
    val songId: Long,
    val position: Int,
)

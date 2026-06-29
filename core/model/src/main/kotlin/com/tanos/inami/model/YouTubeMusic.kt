package com.tanos.inami.model

data class YouTubeMusicPlaylist(
    val id: String,
    val title: String,
    val trackCount: Int? = null,
    val thumbnailUrl: String? = null,
    val isLikedSongs: Boolean = false,
)

data class YouTubeMusicLibrary(
    val playlists: List<YouTubeMusicPlaylist> = emptyList(),
)

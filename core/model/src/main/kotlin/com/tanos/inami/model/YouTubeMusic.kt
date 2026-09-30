package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
data class YouTubeMusicPlaylist(
    val id: String,
    val title: String,
    val trackCount: Int? = null,
    val thumbnailUrl: String? = null,
    val isLikedSongs: Boolean = false,
)

@Serializable
data class YouTubeMusicLibrary(
    val playlists: List<YouTubeMusicPlaylist> = emptyList(),
)

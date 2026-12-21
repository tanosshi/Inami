package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** A playlist in an online account, YouTube Music or Spotify; see [service]. */
@Serializable
data class YouTubeMusicPlaylist(
    val id: String,
    val title: String,
    val trackCount: Int? = null,
    val thumbnailUrl: String? = null,
    val isLikedSongs: Boolean = false,
    /** The account may add, remove and move its songs. */
    val canEdit: Boolean = true,
    /** The account made it, so its name is the account's to change. */
    val isOwn: Boolean = true,
)

@Serializable
data class YouTubeMusicLibrary(
    val playlists: List<YouTubeMusicPlaylist> = emptyList(),
)

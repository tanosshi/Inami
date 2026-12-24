package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** One album, EP or single as the online catalog lists it. */
@Serializable
data class ArtistRelease(
    val id: String,
    val title: String,
    val artist: String,
    val type: ReleaseType,
    val year: Int? = null,
    val artworkUrl: String? = null,
)

/** Everything an artist released, each type newest first. */
@Serializable
data class ArtistDiscography(
    val artistName: String,
    val imageUrl: String? = null,
    /** The catalog's list of the artist's songs, which also holds features on other artists' releases. */
    val songsPlaylistId: String? = null,
    val releases: List<ArtistRelease> = emptyList(),
)

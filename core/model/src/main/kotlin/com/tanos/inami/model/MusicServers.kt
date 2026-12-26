package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class MusicServerKind(val label: String) {
    /** Navidrome, Airsonic, Gonic, Subsonic and every other server with the Subsonic interface. */
    SUBSONIC("Subsonic"),
    JELLYFIN("Jellyfin"),
}

/** A music server the user signed in to. Its password or token never leaves the credential store. */
data class MusicServer(
    val id: String,
    val kind: MusicServerKind,
    val name: String,
    val url: String,
    val username: String,
    /** The server refused the saved sign-in; its music opens again after a new one. */
    val needsSignIn: Boolean = false,
) {
    val encrypted: Boolean get() = url.startsWith("https://")
}

data class ServerSong(
    val id: String,
    /** The song's `inami-server://` address, which holds no secret and stays the same between sign-ins. */
    val uri: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val albumArtist: String = "",
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val durationMs: Long = 0L,
    val coverUri: String? = null,
    val fileExtension: String? = null,
    val sizeBytes: Long = 0L,
    /** More than one is separated by a semicolon. */
    val genre: String? = null,
    val year: Int = 0,
    val bitrate: Int? = null,
    val sampleRate: Int? = null,
    val mimeType: String? = null,
)

data class ServerAlbum(
    val id: String,
    val name: String,
    val artist: String,
    val coverUri: String? = null,
    val songCount: Int = 0,
    val year: Int? = null,
)

data class ServerArtist(
    val id: String,
    val name: String,
    val coverUri: String? = null,
    val albumCount: Int = 0,
)

data class ServerPlaylist(
    val id: String,
    val name: String,
    val coverUri: String? = null,
    val songCount: Int = 0,
)

enum class ServerAlbumOrder { NEWEST, NAME }

/** Part of a long list. [nextOffset] is where the next part starts, or null at the end. */
data class ServerPage<T>(val items: List<T>, val nextOffset: Int?)

data class ServerSearchResult(
    val artists: List<ServerArtist> = emptyList(),
    val albums: List<ServerAlbum> = emptyList(),
    val songs: List<ServerSong> = emptyList(),
) {
    val isEmpty: Boolean get() = artists.isEmpty() && albums.isEmpty() && songs.isEmpty()
}

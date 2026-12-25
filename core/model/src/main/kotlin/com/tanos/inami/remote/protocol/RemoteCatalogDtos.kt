package com.tanos.inami.remote.protocol

import kotlinx.serialization.Serializable

@Serializable
data class RemoteArtistRef(val id: String, val name: String? = null)

@Serializable
data class RemoteAlbumRef(val id: String, val title: String? = null)

@Serializable
data class RemoteGenreRef(val id: String, val name: String? = null)

/** Artwork is resolved through an authenticated ID route, never a host filesystem location. */
@Serializable
data class RemoteArtworkRef(
    val entity: String,
    val id: String,
    val revision: String,
)

@Serializable
data class RemoteSongDto(
    val id: String,
    val mediaId: String = id,
    val title: String? = null,
    val artists: List<RemoteArtistRef> = emptyList(),
    val album: RemoteAlbumRef? = null,
    val albumArtist: String? = null,
    val year: Int? = null,
    val genres: List<RemoteGenreRef> = emptyList(),
    val folderId: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val durationMs: Long = 0,
    val dateAddedMs: Long? = null,
    val lastPlayedMs: Long? = null,
    val playCount: Long? = null,
    val favourite: Boolean? = null,
    val available: Boolean = true,
    val downloaded: Boolean? = null,
    val artwork: RemoteArtworkRef? = null,
    val lookupIdentity: RemoteLookupIdentity? = null,
    val revision: Long = 0,
)

@Serializable
data class RemoteAlbumDto(
    val id: String,
    val title: String? = null,
    val albumArtist: String? = null,
    val artists: List<RemoteArtistRef> = emptyList(),
    val year: Int? = null,
    val genres: List<RemoteGenreRef> = emptyList(),
    val songCount: Int = 0,
    val discCount: Int = 0,
    val durationMs: Long = 0,
    val artwork: RemoteArtworkRef? = null,
    val dateAddedMs: Long? = null,
    val playCount: Long? = null,
    val revision: Long = 0,
)

@Serializable
data class RemoteArtistDto(
    val id: String,
    val name: String? = null,
    val artwork: RemoteArtworkRef? = null,
    val genres: List<RemoteGenreRef> = emptyList(),
    val albumCount: Int = 0,
    val songCount: Int = 0,
    val playCount: Long? = null,
    val revision: Long = 0,
)

@Serializable
data class RemoteGenreDto(
    val id: String,
    val name: String? = null,
    val songCount: Int = 0,
    val playCount: Long? = null,
    val revision: Long = 0,
)

/** Folder relationships are logical IDs. No raw path, content URI or SAF URI is serialized. */
@Serializable
data class RemoteFolderDto(
    val id: String,
    val name: String? = null,
    val parentId: String? = null,
    val songCount: Int = 0,
    val revision: Long = 0,
)

@Serializable
data class RemotePlaylistDto(
    val id: String,
    val name: String? = null,
    val description: String? = null,
    val artwork: RemoteArtworkRef? = null,
    val createdAtMs: Long? = null,
    val modifiedAtMs: Long? = null,
    val songCount: Int = 0,
    val durationMs: Long = 0,
    val source: String? = null,
    val syncState: String? = null,
    val smart: Boolean = false,
    val revision: Long = 0,
)

/** Item identity survives reorders and distinguishes duplicate songs. */
@Serializable
data class RemotePlaylistItemDto(
    val itemId: String,
    val songId: String,
    val position: Int,
)

@Serializable
data class RemoteFavoriteDto(
    val entity: String,
    val id: String,
    val favorite: Boolean,
    val revision: Long = 0,
)

@Serializable
data class RemoteHistoryEntryDto(
    val id: String,
    val songId: String,
    val playedAtMs: Long,
    val listenedMs: Long? = null,
    val revision: Long = 0,
)

@Serializable
data class RemoteStatsDto(
    val recentSongIds: List<String> = emptyList(),
    val topSongIds: List<String> = emptyList(),
    val artistPlayCounts: Map<String, Long> = emptyMap(),
    val genrePlayCounts: Map<String, Long> = emptyMap(),
    val revision: Long = 0,
)

@Serializable
enum class RemoteLyricsKind { NONE, PLAIN, SYNCED }

@Serializable
data class RemoteLyricLineDto(
    val id: String,
    val text: String,
    val timestampMs: Long? = null,
    val translation: String? = null,
)

@Serializable
data class RemoteLyricsDto(
    val songId: String,
    val kind: RemoteLyricsKind = RemoteLyricsKind.NONE,
    val text: String? = null,
    val lines: List<RemoteLyricLineDto> = emptyList(),
    /** [com.tanos.inami.model.LyricsAttribution.tags] of lyrics whose source has to be named. */
    val attribution: String? = null,
    val source: String? = null,
    val revision: Long = 0,
)

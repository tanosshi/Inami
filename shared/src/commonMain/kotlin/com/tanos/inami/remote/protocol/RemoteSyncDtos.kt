package com.tanos.inami.remote.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

@Serializable
data class RemotePage<T>(
    val items: List<T>,
    val snapshotRevision: Long,
    val nextCursor: String? = null,
    val total: Long? = null,
) {
    init {
        require(snapshotRevision >= 0)
        require(total == null || total >= 0)
    }
}

@Serializable
enum class RemoteEntityType { SONG, ALBUM, ARTIST, GENRE, FOLDER, PLAYLIST, PLAYLIST_ITEM, FAVORITE, HISTORY, STATS, LYRICS, ARTWORK, PROVIDER }

@Serializable
enum class RemoteChangeOperation { UPSERT, DELETE }

/** UPSERT carries the matching explicit DTO JSON. DELETE carries only identity. */
@Serializable
data class RemoteChange(
    val revision: Long,
    val entity: RemoteEntityType,
    val operation: RemoteChangeOperation,
    val id: String,
    val payload: JsonElement? = null,
)

@Serializable
data class RemoteChanges(
    val fromRevision: Long,
    val toRevision: Long,
    val changes: List<RemoteChange> = emptyList(),
    val fullResyncRequired: Boolean = false,
    val nextCursor: String? = null,
) {
    init { require(fromRevision >= 0 && toRevision >= fromRevision) }
}

/** Unknown event types can be ignored while retained revision signals still trigger synchronization. */
@Serializable
data class RemoteEventEnvelope(
    val type: String,
    val revision: Long? = null,
    val payload: JsonElement = JsonNull,
    val protocolVersion: Int = INAMI_REMOTE_PROTOCOL_VERSION,
)

object RemoteEventTypes {
    const val CONNECTION_READY = "connection.ready"
    const val PLAYBACK_STATE = "playback.state"
    const val PLAYBACK_TRACK_CHANGED = "playback.track_changed"
    const val PLAYBACK_POSITION = "playback.position"
    const val PLAYBACK_BUFFERING = "playback.buffering"
    const val QUEUE_CHANGED = "queue.changed"
    const val LIBRARY_REVISION = "library.revision"
    const val SONG_CHANGED = "song.changed"
    const val SONG_DELETED = "song.deleted"
    const val ALBUM_CHANGED = "album.changed"
    const val ARTIST_CHANGED = "artist.changed"
    const val GENRE_CHANGED = "genre.changed"
    const val PLAYLIST_CHANGED = "playlist.changed"
    const val PLAYLIST_DELETED = "playlist.deleted"
    const val FAVOURITES_CHANGED = "favourites.changed"
    const val HISTORY_CHANGED = "history.changed"
    const val STATS_CHANGED = "stats.changed"
    const val LYRICS_CURRENT_LINE = "lyrics.current_line"
    const val LYRICS_CHANGED = "lyrics.changed"
    const val ARTWORK_CHANGED = "artwork.changed"
    const val THEME_CHANGED = "theme.changed"
    const val PROVIDERS_CHANGED = "providers.changed"
    const val PERMISSIONS_CHANGED = "permissions.changed"
    const val AUTH_REVOKED = "auth.revoked"
    const val SERVER_SHUTDOWN = "server.shutdown"
    /** Local transport signal after bounded event overflow; not a host collection payload. */
    const val RESYNC_REQUIRED = "sync.required"
}

@Serializable
data class RemoteErrorEnvelope(val error: RemoteError)

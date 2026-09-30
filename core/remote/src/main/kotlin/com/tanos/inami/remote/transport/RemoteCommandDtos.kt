package com.tanos.inami.remote.transport

import com.tanos.inami.remote.protocol.RemotePlaylistDto
import com.tanos.inami.remote.protocol.RemotePlaylistItemDto
import com.tanos.inami.remote.protocol.RemoteRepeatMode
import kotlinx.serialization.Serializable

object RemoteRequestLimits {
    const val DEFAULT_PAGE_SIZE = 250
    const val MAX_PAGE_SIZE = 500
    const val DEFAULT_CHANGES_LIMIT = 500

    /** Bound for bulk queue/playlist arrays (FOCUS §168). */
    const val MAX_BULK_ITEMS = 500
    const val MAX_NAME_LENGTH = 200
    const val MAX_DESCRIPTION_LENGTH = 2_000
}

/** One page of a paged collection. [snapshotRevision] pins follow-up pages to the first page's revision. */
data class RemotePageRequest(
    val cursor: String? = null,
    val limit: Int = RemoteRequestLimits.DEFAULT_PAGE_SIZE,
    val snapshotRevision: Long? = null,
) {
    init {
        require(limit in 1..RemoteRequestLimits.MAX_PAGE_SIZE) { "Page limit must be between 1 and 500" }
        require(cursor == null || cursor.isNotBlank()) { "Cursor must be null or non-blank" }
        require(snapshotRevision == null || snapshotRevision >= 0) { "Snapshot revision must not be negative" }
    }
}

enum class RemoteFavoriteEntity(val wireName: String) {
    SONG("song"),
    ALBUM("album"),
    PLAYLIST("playlist"),
}

sealed interface RemoteArtworkResponse {
    class Image(
        val bytes: ByteArray,
        val mimeType: String,
        val etag: String,
    ) : RemoteArtworkResponse {
        override fun toString(): String = "Image(mimeType=$mimeType, size=${bytes.size}, etag=$etag)"
    }

    data object NotModified : RemoteArtworkResponse
}

// Wire request bodies shared by client transports and the host server.

@Serializable
data class RemoteSeekRequest(val positionMs: Long) {
    init {
        require(positionMs >= 0) { "Seek position must not be negative" }
    }
}

@Serializable
data class RemoteShuffleRequest(val enabled: Boolean)

@Serializable
data class RemoteRepeatRequest(val mode: RemoteRepeatMode)

/**
 * Plays either an existing queue item or a new host-song list. Songs are identified by host IDs only,
 * never by title/artist (FOCUS §160).
 */
@Serializable
data class RemotePlayItemRequest(
    val queueItemId: String? = null,
    val songIds: List<String> = emptyList(),
    val startIndex: Int = 0,
    val expectedQueueRevision: Long? = null,
    val stage: RemoteQueueStage? = null,
) {
    init {
        require((queueItemId != null) != songIds.isNotEmpty()) { "Specify either a queue item or song IDs" }
        require(songIds.size <= RemoteRequestLimits.MAX_BULK_ITEMS) { "Too many songs" }
        require(songIds.isEmpty() || startIndex in 0 until (stage?.total ?: songIds.size)) { "Start index out of range" }
        if (stage != null) {
            require(queueItemId == null && songIds.isNotEmpty() && expectedQueueRevision != null)
            require(stage.offset + songIds.size <= stage.total)
        }
    }
}

/** No batch may become audible before the final one has been validated. */
@Serializable
data class RemoteQueueStage(val id: String, val offset: Int, val total: Int) {
    init {
        require(id.length in 1..128 && id.all { it.isLetterOrDigit() || it == '-' })
        require(total in 1..10_000 && offset in 0 until total)
    }
}

@Serializable
data class RemoteQueueAddRequest(val songIds: List<String>, val expectedRevision: Long) {
    init {
        requireBulk(songIds)
    }
}

@Serializable
data class RemoteQueueRemoveRequest(val itemIds: List<String>, val expectedRevision: Long) {
    init {
        requireBulk(itemIds)
    }
}

@Serializable
data class RemoteQueueMoveRequest(val itemId: String, val toIndex: Int, val expectedRevision: Long) {
    init {
        require(toIndex >= 0) { "Target index must not be negative" }
    }
}

@Serializable
data class RemotePlaylistCreateRequest(val name: String, val description: String? = null) {
    init {
        require(name.isNotBlank() && name.length <= RemoteRequestLimits.MAX_NAME_LENGTH) { "Invalid playlist name" }
        require(description == null || description.length <= RemoteRequestLimits.MAX_DESCRIPTION_LENGTH) {
            "Playlist description too long"
        }
    }
}

@Serializable
data class RemotePlaylistUpdateRequest(
    val expectedRevision: Long,
    val name: String? = null,
    val description: String? = null,
) {
    init {
        require(name == null || (name.isNotBlank() && name.length <= RemoteRequestLimits.MAX_NAME_LENGTH)) {
            "Invalid playlist name"
        }
        require(description == null || description.length <= RemoteRequestLimits.MAX_DESCRIPTION_LENGTH) {
            "Playlist description too long"
        }
    }
}

@Serializable
data class RemotePlaylistItemsAddRequest(val songIds: List<String>, val expectedRevision: Long) {
    init {
        requireBulk(songIds)
    }
}

@Serializable
data class RemotePlaylistItemsRemoveRequest(val itemIds: List<String>, val expectedRevision: Long) {
    init {
        requireBulk(itemIds)
    }
}

/** Reorder by stable item identity plus expected revision, never by bare indices (FOCUS §110). */
@Serializable
data class RemotePlaylistItemMoveRequest(val itemId: String, val toIndex: Int, val expectedRevision: Long) {
    init {
        require(toIndex >= 0) { "Target index must not be negative" }
    }
}

@Serializable
data class RemoteFavoriteRequest(val favorite: Boolean)

/** Pairing status poll body: the client-held secret travels in the body, never in the URL. */
@Serializable
data class RemotePairingStatusRequest(val clientSecret: String) {
    override fun toString(): String = "RemotePairingStatusRequest(clientSecret=[REDACTED])"
}

/** Authoritative host response to a playlist mutation (FOCUS §111). */
@Serializable
data class RemotePlaylistMutationResult(
    val playlist: RemotePlaylistDto,
    val addedItems: List<RemotePlaylistItemDto> = emptyList(),
)

private fun requireBulk(ids: List<String>) {
    require(ids.isNotEmpty()) { "At least one item is required" }
    require(ids.size <= RemoteRequestLimits.MAX_BULK_ITEMS) { "Too many items" }
    require(ids.none(String::isBlank)) { "Item IDs must not be blank" }
}

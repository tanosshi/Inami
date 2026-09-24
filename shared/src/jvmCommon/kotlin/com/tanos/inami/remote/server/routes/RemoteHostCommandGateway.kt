package com.tanos.inami.remote.server.routes

import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.remote.host.RemoteHostBackend
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteLyricsDto
import com.tanos.inami.remote.protocol.RemotePlaylistDto
import com.tanos.inami.remote.transport.*
import kotlinx.coroutines.CoroutineDispatcher

/** Host-only operations; local file locations never cross the wire. */
interface RemoteHostCommandBackend : RemoteHostBackend {
    val commands: RemoteHostCommandGateway
}

interface RemoteHostCommandGateway {
    /** Android uses Main.immediate; tests/desktop use the player's owning dispatcher. */
    val playerDispatcher: CoroutineDispatcher

    /** Resolve bounded logical song IDs in order, preserving duplicates. Missing items fail. */
    suspend fun resolveSongs(ids: List<String>): List<MediaItemSpec>

    /** True only for an entity contained in a playlist visible to this paired client. */
    suspend fun isInAccessiblePlaylist(entity: RemoteEntityType, id: String): Boolean

    suspend fun lyrics(songId: String): RemoteLyricsDto
    suspend fun setFavorite(entity: RemoteFavoriteEntity, id: String, favorite: Boolean)

    suspend fun createPlaylist(request: RemotePlaylistCreateRequest): RemotePlaylistDto

    /**
     * Mutations must compare expectedRevision atomically with local writes. A stale revision throws
     * RemoteServerException(CONFLICT). Item IDs identify occurrences, never just song IDs. Every successful playlist/item mutation returns a DTO with an advanced revision.
     * Read-only/smart/imported playlists fail explicitly when their local repository cannot edit them.
     */
    suspend fun updatePlaylist(id: String, request: RemotePlaylistUpdateRequest): RemotePlaylistDto
    suspend fun deletePlaylist(id: String, expectedRevision: Long)
    suspend fun addPlaylistItems(id: String, request: RemotePlaylistItemsAddRequest): RemotePlaylistMutationResult
    suspend fun removePlaylistItems(id: String, request: RemotePlaylistItemsRemoveRequest): RemotePlaylistDto
    suspend fun movePlaylistItem(id: String, request: RemotePlaylistItemMoveRequest): RemotePlaylistDto
}

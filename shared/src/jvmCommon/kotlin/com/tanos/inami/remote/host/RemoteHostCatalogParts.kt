package com.tanos.inami.remote.host

import com.tanos.inami.database.SongEntity
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemotePlaylistDto
import com.tanos.inami.remote.protocol.RemotePlaylistItemDto
import com.tanos.inami.remote.server.RemoteServerException
import kotlinx.coroutines.flow.Flow

/** Smart playlists a host shares, when its platform has them. Their IDs start with `smart:`. */
interface RemoteHostSmartPlaylists {
    suspend fun page(after: Long, limit: Int, contentRevision: Long): List<RemotePlaylistDto>
    suspend fun byIds(ids: List<String>, contentRevision: Long): List<RemotePlaylistDto>
    suspend fun items(value: String, cursor: String?, limit: Int): RemoteHostPage<RemotePlaylistItemDto>
    suspend fun exists(value: String): Boolean

    /** Whether any smart playlist includes the song, album, artist or genre [target]. */
    suspend fun contains(entity: RemoteEntityType, target: Long): Boolean

    companion object {
        fun isSmart(value: String) = value.startsWith("smart:")

        /** Smart playlists are read-only over Remote. */
        fun rejectMutation(value: String) {
            if (isSmart(value)) throw RemoteServerException(RemoteErrorCode.PERMISSION_DENIED)
        }

        /** A host without smart playlists. */
        val NONE: RemoteHostSmartPlaylists = object : RemoteHostSmartPlaylists {
            override suspend fun page(after: Long, limit: Int, contentRevision: Long) = emptyList<RemotePlaylistDto>()
            override suspend fun byIds(ids: List<String>, contentRevision: Long) = emptyList<RemotePlaylistDto>()
            override suspend fun items(value: String, cursor: String?, limit: Int): RemoteHostPage<RemotePlaylistItemDto> =
                throw RemoteServerException(RemoteErrorCode.NOT_FOUND)
            override suspend fun exists(value: String) = false
            override suspend fun contains(entity: RemoteEntityType, target: Long) = false
        }
    }
}

/** Runs a host mutation's checks and writes in one database transaction. */
interface RemoteHostTransactions {
    suspend fun <T> transaction(block: suspend () -> T): T
}

/** Where a host's songs live, as folders with logical IDs; paths never go on the wire. */
interface RemoteHostFolderResolver {
    val tree: RemoteFolderTree

    /** Emits when the folder key was replaced, so every folder ID changed. */
    val keyReplaced: Flow<Unit>

    suspend fun resolve(songs: List<SongEntity>): Map<Long, RemoteFolderLocation>
}

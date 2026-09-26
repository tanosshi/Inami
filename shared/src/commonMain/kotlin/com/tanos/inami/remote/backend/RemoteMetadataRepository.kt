package com.tanos.inami.remote.backend

import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemoteMetadataEditOutcome
import com.tanos.inami.remote.protocol.RemoteMetadataEditRequest

/**
 * Changes another device's song info with that device's own tag writer (G11). Nothing is written on this device;
 * the saved song goes into this device's mirror right away so lists update before the next sync.
 */
class RemoteMetadataRepository(private val context: RemoteBackendContext) {
    suspend fun edit(songId: Long, request: RemoteMetadataEditRequest): RemoteMetadataEditOutcome {
        context.requireWritable { it.metadataEditing }
        val remoteId = context.remoteId(RemoteEntityType.SONG, songId) ?: throw RemoteBackendException(RemoteErrorCode.NOT_FOUND)
        val result = context.transport.editSongMetadata(remoteId, request).orThrow()
        result.song?.takeIf { it.id == remoteId }?.let { context.cache.putSongs(context.deviceId, listOf(it)) }
        return result.outcome
    }
}

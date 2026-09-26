package com.tanos.inami.remote.backend

import com.tanos.inami.remote.protocol.RemoteDownloadDto
import com.tanos.inami.remote.protocol.RemoteDownloadStartResult
import com.tanos.inami.remote.protocol.RemoteSongIdsRequest

/**
 * Downloads on another device (G02, FOCUS §50): the other device downloads with its own pipeline into its own
 * folder. Nothing is downloaded to this device, and this device's download tools are never used.
 */
class RemoteDownloadsRepository(private val context: RemoteBackendContext) {
    /** How many songs the other device started downloading; songs it already stores are skipped. */
    suspend fun download(songIds: List<Long>): RemoteDownloadStartResult {
        if (songIds.isEmpty()) return RemoteDownloadStartResult()
        context.requireWritable { it.downloads && it.libraryBrowsing }
        val remoteIds = context.remoteSongIds(songIds).distinct()
        val results = remoteIds.chunked(RemoteSongIdsRequest.MAX_SONGS).map { context.transport.startDownloads(it).orThrow() }
        return RemoteDownloadStartResult(results.flatMap { it.songIds }, results.any { it.destinationMissing })
    }

    /** The other device's recent downloads, oldest first. Titles are song info, so metadata must be shared too. */
    suspend fun downloads(): List<RemoteDownloadDto> {
        context.requireWritable { it.downloads && it.metadata }
        return context.transport.downloads().orThrow().items
    }
}

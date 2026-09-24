package com.tanos.inami.remote.backend

import com.tanos.inami.remote.cache.RemoteArtworkCacheEntity
import com.tanos.inami.remote.host.RemoteArtworkSize
import com.tanos.inami.remote.protocol.RemoteArtworkRef
import com.tanos.inami.remote.transport.RemoteArtworkResponse
import com.tanos.inami.remote.transport.RemoteResult
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Platform storage for downloaded Remote artwork. Only names from [RemoteArtworkRepository.fileName] are used. */
interface RemoteArtworkFileStore {
    suspend fun exists(name: String): Boolean

    suspend fun write(name: String, bytes: ByteArray)

    suspend fun delete(name: String)

    /** Location an image loader can open, e.g. a `file:` URI. */
    fun uri(name: String): String
}

/**
 * Host artwork by logical reference (FOCUS §41-42). Each cached image is keyed by device, entity, ID,
 * revision and size; file names are hashes and never host strings. A matching cached revision needs
 * no request; otherwise the cached ETag is revalidated with If-None-Match. Offline, a cached image is
 * reused and a missing one resolves to null so the UI shows its placeholder. Nothing is shown once
 * the host stops sharing artwork or revokes this device.
 */
class RemoteArtworkRepository(
    private val context: RemoteBackendContext,
    private val files: RemoteArtworkFileStore,
) {
    private val deviceId get() = context.deviceId
    private val dao get() = context.dao

    /** Requests for the same image are serialized so one download writes one file. */
    private val locks = List(LOCK_STRIPES) { Mutex() }

    /** Resolves an `inami-remote://` artwork URI of this device; null means placeholder. */
    suspend fun resolve(uri: String, size: RemoteArtworkSize): String? {
        val (uriDevice, ref) = RemoteUris.parseArtwork(uri) ?: return null
        return if (uriDevice == deviceId) load(ref, size) else null
    }

    suspend fun load(ref: RemoteArtworkRef, size: RemoteArtworkSize): String? {
        if (ref.entity !in ENTITIES || ref.id.isBlank() || ref.revision.isBlank()) return null
        if (!allowed()) return null
        val name = fileName(deviceId, ref, size)
        return locks[(name.hashCode() and Int.MAX_VALUE) % LOCK_STRIPES].withLock { loadLocked(ref, size, name) }
    }

    /**
     * Access is checked again after every suspension (lock wait, cache/file reads, the host response)
     * and after persisting, so a sharing change or revocation during a load never returns or restores
     * artwork the host no longer shares.
     */
    private suspend fun loadLocked(ref: RemoteArtworkRef, size: RemoteArtworkSize, name: String): String? {
        if (!allowed()) return null
        val entry = dao.artworkEntry(deviceId, ref.entity, ref.id, size.maxDimensionPx)
        val cachedFile = entry?.file?.takeIf { isCacheFileName(it) && files.exists(it) }
        if (!allowed()) return null
        if (entry != null && cachedFile != null && entry.revision == ref.revision) return files.uri(cachedFile)
        if (!context.isConnected) return cachedFile?.let(files::uri)

        val etag = entry?.etag?.takeIf { cachedFile != null }
        val result = context.transport.artwork(ref, size.maxDimensionPx, etag)
        if (!allowed()) return null
        if (result is RemoteResult.Failure) {
            // Withdrawn access hides cached artwork too; transient failures keep the permitted copy.
            return if (result.code in RemoteBackendContext.ACCESS_DENIED) null else cachedFile?.let(files::uri)
        }
        return when (val response = (result as RemoteResult.Success).value) {
            RemoteArtworkResponse.NotModified -> {
                if (entry == null || cachedFile == null) return null
                dao.putArtwork(entry.copy(revision = ref.revision))
                persisted(ref, size, cachedFile)
            }
            is RemoteArtworkResponse.Image -> {
                if (!response.mimeType.startsWith("image/") || response.bytes.isEmpty()) return cachedFile?.let(files::uri)
                files.write(name, response.bytes)
                dao.putArtwork(RemoteArtworkCacheEntity(deviceId, ref.entity, ref.id, size.maxDimensionPx, ref.revision,
                    response.etag.takeIf { it.isNotBlank() }, name))
                if (cachedFile != null && cachedFile != name) files.delete(cachedFile)
                persisted(ref, size, name)
            }
        }
    }

    /** Returns the stored file, or removes it again when access was withdrawn while it was being stored. */
    private suspend fun persisted(ref: RemoteArtworkRef, size: RemoteArtworkSize, file: String): String? {
        if (allowed()) return files.uri(file)
        files.delete(file)
        dao.deleteArtworkEntry(deviceId, ref.entity, ref.id, size.maxDimensionPx)
        return null
    }

    private fun allowed(): Boolean = context.canShowShared { it.artwork }

    /**
     * Deletes artwork files released when a device cache is cleared (the sync `onArtworkFilesRemoved`
     * callback). Names this repository never creates are ignored.
     */
    suspend fun deleteFiles(names: List<String>) {
        names.filter(::isCacheFileName).forEach { files.delete(it) }
    }

    companion object {
        private const val LOCK_STRIPES = 16
        private val ENTITIES = setOf("song", "album", "artist", "playlist")
        private val CACHE_FILE = Regex("ra_[0-9a-f]{32}\\.img")

        fun isCacheFileName(name: String): Boolean = CACHE_FILE.matches(name)

        /** 128-bit hash of device, entity, ID, revision and size; independent of host-provided text shape. */
        fun fileName(deviceId: String, ref: RemoteArtworkRef, size: RemoteArtworkSize): String {
            val key = listOf(deviceId, ref.entity, ref.id, ref.revision, size.wireName).joinToString("\u0000")
                .encodeToByteArray()
            return "ra_" + hex(fnv1a(key, FNV_OFFSET_A)) + hex(fnv1a(key, FNV_OFFSET_B)) + ".img"
        }

        private fun fnv1a(bytes: ByteArray, offset: Long): Long {
            var hash = offset
            for (byte in bytes) {
                hash = hash xor (byte.toLong() and 0xff)
                hash *= FNV_PRIME
            }
            return hash
        }

        private fun hex(value: Long): String = value.toULong().toString(16).padStart(16, '0')

        private const val FNV_OFFSET_A = -3750763034362895579L
        private const val FNV_OFFSET_B = 7809847782465536322L
        private const val FNV_PRIME = 1099511628211L
    }
}

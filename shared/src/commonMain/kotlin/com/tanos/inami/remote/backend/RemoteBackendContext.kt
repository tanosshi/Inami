package com.tanos.inami.remote.backend

import com.tanos.inami.remote.cache.RemoteCacheDao
import com.tanos.inami.remote.cache.RemoteCacheStore
import com.tanos.inami.remote.protocol.RemoteArtworkRef
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.transport.RemoteConnectionState
import com.tanos.inami.remote.transport.RemoteResult
import com.tanos.inami.remote.transport.RemoteTransport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow

/**
 * Everything the Remote repositories of one host device share (FOCUS §24-25): the transport for
 * host-authoritative mutations, the device's cache mirror for reads, and the host's current
 * capabilities from bootstrap / `permissions.changed`.
 */
class RemoteBackendContext(
    val deviceId: String,
    val transport: RemoteTransport,
    val cache: RemoteCacheStore,
    val capabilities: StateFlow<RemoteCapabilities>,
) {
    init {
        require(deviceId.isNotBlank()) { "Device ID must not be blank" }
    }

    val dao: RemoteCacheDao get() = cache.dao

    val isConnected: Boolean get() = transport.connectionState.value is RemoteConnectionState.Connected

    /**
     * Mutations go to the host only while connected and only when the host allows them; they are
     * never queued for later (FOCUS §138). Throws [RemoteBackendException] otherwise.
     */
    fun requireWritable(allowed: (RemoteCapabilities) -> Boolean) {
        when (val state = transport.connectionState.value) {
            is RemoteConnectionState.Connected -> Unit
            is RemoteConnectionState.Lost -> throw RemoteBackendException(state.code)
            else -> throw RemoteBackendException(RemoteErrorCode.HOST_OFFLINE)
        }
        if (!allowed(capabilities.value)) throw RemoteBackendException(RemoteErrorCode.PERMISSION_DENIED)
    }

    /**
     * Whether cached shared content (lyrics, artwork) may be shown: only while the host shares it and
     * has not revoked or denied this device. A plain offline host keeps its permitted cache visible.
     */
    fun canShowShared(allowed: (RemoteCapabilities) -> Boolean): Boolean {
        val state = transport.connectionState.value
        if (state is RemoteConnectionState.Lost && state.code in ACCESS_DENIED) return false
        return allowed(capabilities.value)
    }

    /** Why shared content is hidden: the revocation/denial code of a lost connection, else PERMISSION_DENIED. */
    fun deniedCode(): RemoteErrorCode =
        (transport.connectionState.value as? RemoteConnectionState.Lost)?.code?.takeIf { it in ACCESS_DENIED }
            ?: RemoteErrorCode.PERMISSION_DENIED

    /** Host ID of a cached row, or null when this device's cache has no such domain ID. */
    suspend fun remoteId(entity: RemoteEntityType, cacheId: Long): String? =
        cache.rowByCacheId(deviceId, entity, cacheId)?.remoteId

    fun remoteIdFlow(entity: RemoteEntityType, cacheId: Long): Flow<String?> = flow { emit(remoteId(entity, cacheId)) }

    /** Host song IDs for [songIds] in order, duplicates preserved; unknown IDs fail with NOT_FOUND. */
    suspend fun remoteSongIds(songIds: List<Long>): List<String> {
        val byCacheId = songIds.distinct().chunked(MAX_SQL_IDS)
            .flatMap { dao.songsByCacheIds(deviceId, it) }
            .associate { it.cacheId to it.remoteId }
        return songIds.map { byCacheId[it] ?: throw RemoteBackendException(RemoteErrorCode.NOT_FOUND) }
    }

    /** Cache song IDs for host [songIds] in order; songs missing from the cache are skipped. */
    suspend fun songCacheIds(songIds: List<String>): List<Long> {
        val byRemoteId = songIds.distinct().chunked(MAX_SQL_IDS)
            .flatMap { dao.songIds(deviceId, it) }
            .associate { it.remoteId to it.cacheId }
        return songIds.mapNotNull { byRemoteId[it] }
    }

    companion object {
        /** Stays below SQLite's bound-parameter limit together with the device ID. */
        const val MAX_SQL_IDS = 900

        /** Host answers that withdraw access: cached shared content must not be shown after them. */
        val ACCESS_DENIED: Set<RemoteErrorCode> = setOf(
            RemoteErrorCode.PERMISSION_DENIED,
            RemoteErrorCode.AUTH_DENIED,
            RemoteErrorCode.AUTH_REVOKED,
        )
    }
}

/**
 * A Remote operation failed. [code] is the only detail (FOCUS §82-83): no host text, URL or
 * credential ever reaches the message. UI maps the code to user text.
 */
class RemoteBackendException(val code: RemoteErrorCode) : IllegalStateException(code.name)

/** A local-only feature (YouTube cross-sync, M3U import, custom covers, translation) used on a Remote device. */
class RemoteUnsupportedException(feature: String) : UnsupportedOperationException("$feature is not available for Remote devices")

internal fun <T> RemoteResult<T>.orThrow(): T = when (this) {
    is RemoteResult.Success -> value
    is RemoteResult.Failure -> throw RemoteBackendException(code)
}

/**
 * Logical `inami-remote://` URIs for Remote domain models (FOCUS §159-160). They never point at a
 * host file and must never reach local player, file or download services; [isRemote] lets those
 * services reject them.
 */
object RemoteUris {
    const val SCHEME = "inami-remote"
    private const val PREFIX = "$SCHEME://"

    fun isRemote(uri: String?): Boolean = uri?.startsWith(PREFIX) == true

    fun song(deviceId: String, songId: String): String = "$PREFIX${encode(deviceId)}/song/${encode(songId)}"

    fun artwork(deviceId: String, ref: RemoteArtworkRef): String =
        "$PREFIX${encode(deviceId)}/artwork/${encode(ref.entity)}/${encode(ref.id)}?revision=${encode(ref.revision)}"

    /** (deviceId, songId) of a song URI, or null. */
    fun parseSong(uri: String): Pair<String, String>? {
        val parts = segments(uri) ?: return null
        if (parts.size != 3 || parts[1] != "song") return null
        val deviceId = decode(parts[0]) ?: return null
        val songId = decode(parts[2]) ?: return null
        return deviceId to songId
    }

    /** (deviceId, artwork reference) of an artwork URI, or null. */
    fun parseArtwork(uri: String): Pair<String, RemoteArtworkRef>? {
        if (!isRemote(uri)) return null
        val path = uri.removePrefix(PREFIX).substringBefore('?')
        val query = uri.substringAfter('?', missingDelimiterValue = "")
        val parts = path.split('/')
        if (parts.size != 4 || parts[1] != "artwork" || !query.startsWith("revision=")) return null
        val deviceId = decode(parts[0]) ?: return null
        val entity = decode(parts[2]) ?: return null
        val id = decode(parts[3]) ?: return null
        val encodedRevision = query.removePrefix("revision=")
        val revision = if (encodedRevision.isEmpty()) "" else decode(encodedRevision) ?: return null
        return deviceId to RemoteArtworkRef(entity, id, revision)
    }

    private fun segments(uri: String): List<String>? =
        if (isRemote(uri) && '?' !in uri) uri.removePrefix(PREFIX).split('/') else null

    private fun encode(value: String): String = buildString {
        for (byte in value.encodeToByteArray()) {
            val char = (byte.toInt() and 0xff).toChar()
            if (char.isLetterOrDigit() && char.code < 0x80 || char in "-._~") {
                append(char)
            } else {
                append('%').append(HEX[(byte.toInt() shr 4) and 0xf]).append(HEX[byte.toInt() and 0xf])
            }
        }
    }

    private fun decode(value: String): String? {
        if (value.isEmpty()) return null
        val bytes = ArrayList<Byte>(value.length)
        var index = 0
        while (index < value.length) {
            val char = value[index]
            if (char == '%') {
                if (index + 2 >= value.length) return null
                val high = HEX.indexOf(value[index + 1].uppercaseChar())
                val low = HEX.indexOf(value[index + 2].uppercaseChar())
                if (high < 0 || low < 0) return null
                bytes += ((high shl 4) or low).toByte()
                index += 3
            } else {
                if (char.code >= 0x80 || !(char.isLetterOrDigit() || char in "-._~")) return null
                bytes += char.code.toByte()
                index++
            }
        }
        return bytes.toByteArray().decodeToString()
    }

    private const val HEX = "0123456789ABCDEF"
}

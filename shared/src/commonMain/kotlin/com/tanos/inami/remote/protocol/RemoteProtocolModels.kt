package com.tanos.inami.remote.protocol

import com.tanos.inami.model.RemotePermission
import kotlinx.serialization.Serializable

const val INAMI_REMOTE_PROTOCOL_VERSION = 2

@Serializable
data class RemoteClientPermissions(
    val granted: Set<RemotePermission> = emptySet(),
) {
    fun allows(permission: RemotePermission): Boolean = permission in granted
}

@Serializable
data class RemoteAudioCapability(
    val streamable: Boolean,
    val downloadable: Boolean,
    val seekable: Boolean,
    val mimeType: String,
    val sizeBytes: Long? = null,
    val audioRevision: String,
    val lookupIdentityAvailable: Boolean,
) {
    init {
        require(mimeType.isNotBlank()) { "Audio MIME type must not be blank" }
        require(sizeBytes == null || sizeBytes >= 0L) { "Audio size must not be negative" }
        require(audioRevision.isNotBlank()) { "Audio revision must not be blank" }
    }
}

@Serializable
data class RemoteLookupIdentity(
    val remoteSongId: String,
    val lookupTitle: String,
    val lookupArtists: List<String>,
    val lookupAlbum: String? = null,
    val durationMs: Long? = null,
    val providerIds: Map<String, String> = emptyMap(),
) {
    init {
        require(remoteSongId.isNotBlank()) { "Remote song ID must not be blank" }
        require(lookupTitle.isNotBlank()) { "Lookup title must not be blank" }
        require(lookupArtists.none(String::isBlank)) { "Lookup artists must not contain blank values" }
        require(durationMs == null || durationMs >= 0L) { "Duration must not be negative" }
    }
}

@Serializable
enum class RemoteErrorCode {
    AUTH_REQUIRED,
    AUTH_DENIED,
    AUTH_REVOKED,
    PERMISSION_DENIED,
    NOT_FOUND,
    INVALID_REQUEST,
    CONFLICT,
    FULL_RESYNC_REQUIRED,
    PLAYER_UNAVAILABLE,
    ITEM_UNAVAILABLE,
    PROVIDER_UNAVAILABLE,
    PROVIDER_RATE_LIMITED,
    SERVER_BUSY,
    INTERNAL_ERROR,
    AUDIO_STREAM_FORBIDDEN,
    AUDIO_DOWNLOAD_FORBIDDEN,
    AUDIO_SOURCE_UNAVAILABLE,
    AUDIO_NOT_SEEKABLE,
    AUDIO_FORMAT_UNSUPPORTED,
    HELPER_REQUIRED,
    HELPER_UNREACHABLE,
    HELPER_PROTOCOL_MISMATCH,
    HELPER_PERMISSION_DENIED,
    RESOLVER_UNAVAILABLE,
    RESOLVER_FAILED,
    RESOLVER_RATE_LIMITED,
    LOW_MATCH_CONFIDENCE,
    CACHE_FULL,
    CACHE_WRITE_FAILED,
    PROTOCOL_UNSUPPORTED,
    HOST_OFFLINE,
    LAN_ONLY,
    IDENTITY_MISMATCH,
    RATE_LIMITED,
    /** Client side only: the host announced it stopped sharing (Remote access turned off or backgrounded). */
    HOST_STOPPED,
}

@Serializable
data class RemoteError(
    val code: RemoteErrorCode,
    val message: String,
    val retryable: Boolean = false,
    /** For PERMISSION_DENIED on audio: the missing right, "stream" or "save". */
    val right: String? = null,
)

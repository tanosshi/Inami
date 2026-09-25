package com.tanos.inami.remote.protocol

import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import kotlinx.serialization.Serializable

@Serializable
enum class RemotePlatform { ANDROID, WINDOWS, LINUX, MACOS, UNKNOWN, LEGACY }

@Serializable
data class RemoteDeviceInfo(
    val id: String,
    val name: String,
    val platform: RemotePlatform = RemotePlatform.UNKNOWN,
    val appVersion: String = "",
    val protocolVersion: Int = INAMI_REMOTE_PROTOCOL_VERSION,
    /** The host's public identity key, sent with an approved pairing so the client can pin it. */
    val identityKey: String? = null,
)

/**
 * Unauthenticated proof that the host at an address holds the identity key for [deviceId]. The client
 * checks it against the key pinned at pairing before it ever sends its token there.
 */
@Serializable
data class RemoteIdentityProof(
    val deviceId: String,
    val protocolVersion: Int,
    val identityKey: String,
    val signature: String,
)

@Serializable
data class RemoteClientInfo(
    val id: String,
    val name: String,
    val app: String = "INAMI",
    val platform: RemotePlatform = RemotePlatform.UNKNOWN,
) {
    val isLegacy: Boolean get() = app != "INAMI" || platform == RemotePlatform.LEGACY
}

@Serializable
data class RemoteCapabilities(
    val playback: Boolean = false,
    val queueEditing: Boolean = false,
    val libraryBrowsing: Boolean = false,
    val playlistBrowsing: Boolean = false,
    val playlistEditing: Boolean = false,
    val favoritesEditing: Boolean = false,
    val metadata: Boolean = false,
    val metadataEditing: Boolean = false,
    val downloads: Boolean = false,
    val fileActions: Boolean = false,
    val history: Boolean = false,
    val lyrics: Boolean = false,
    val artwork: Boolean = false,
    val diagnostics: Boolean = false,
    val volume: Boolean = false,
    /** Supports atomic bounded multi-request queue replacement. */
    val stagedQueue: Boolean = false,
    /** Songs may be played on this device from the host's audio (D2). */
    val streamAudio: Boolean = false,
    /** Songs may be saved to this device. */
    val saveAudio: Boolean = false,
)

/** True when any ability [previous] granted is no longer granted. */
fun RemoteCapabilities.narrows(previous: RemoteCapabilities): Boolean =
    (previous.playback && !playback) || (previous.queueEditing && !queueEditing) ||
        (previous.libraryBrowsing && !libraryBrowsing) || (previous.playlistBrowsing && !playlistBrowsing) ||
        (previous.playlistEditing && !playlistEditing) || (previous.favoritesEditing && !favoritesEditing) ||
        (previous.metadata && !metadata) || (previous.metadataEditing && !metadataEditing) ||
        (previous.downloads && !downloads) || (previous.fileActions && !fileActions) ||
        (previous.history && !history) || (previous.lyrics && !lyrics) || (previous.artwork && !artwork) ||
        (previous.diagnostics && !diagnostics) || (previous.volume && !volume) || (previous.stagedQueue && !stagedQueue) ||
        (previous.streamAudio && !streamAudio) || (previous.saveAudio && !saveAudio)

@Serializable
data class RemoteRevisions(
    val library: Long = 0,
    val playlists: Long = 0,
    val favorites: Long = 0,
    val history: Long = 0,
    val queue: Long = 0,
    val providers: Long = 0,
) {
    init { require(listOf(library, playlists, favorites, history, queue, providers).all { it >= 0 }) }
}

/** Lightweight startup state. Collections are fetched separately and always paged. */
@Serializable
data class RemoteBootstrap(
    val protocolVersion: Int,
    val serverVersion: String,
    val deviceId: String,
    val deviceName: String,
    val platform: RemotePlatform = RemotePlatform.UNKNOWN,
    val capabilities: RemoteCapabilities = RemoteCapabilities(),
    val permissions: RemoteClientPermissions = RemoteClientPermissions(),
    val revisions: RemoteRevisions = RemoteRevisions(),
    val playback: RemotePlaybackSnapshot = RemotePlaybackSnapshot(),
)

@Serializable
data class RemotePairingRequest(
    val client: RemoteClientInfo,
    val requestedAccess: RemoteAccessLevel = RemoteAccessLevel.LIBRARY_AND_PLAYLISTS,
    val requestedPermissions: Set<RemotePermission> = emptySet(),
    /** Random client-generated possession proof, distinct from the displayed verification code. */
    val clientSecret: String,
) {
    override fun toString(): String = "RemotePairingRequest(clientId=${client.id}, clientSecret=[REDACTED])"
}

@Serializable
data class RemotePairingChallenge(
    val requestId: String,
    val code: String,
    val expiresAtEpochMs: Long,
) {
    init { require(code.length == 6 && code.all { it in '0'..'9' }) }
}

@Serializable
enum class RemotePairingStatus { PENDING, APPROVED, DENIED, EXPIRED }

@Serializable
data class RemotePairingResult(
    val requestId: String,
    val status: RemotePairingStatus,
    val device: RemoteDeviceInfo? = null,
    val token: String? = null,
    val permissions: RemoteClientPermissions = RemoteClientPermissions(),
) {
    init { require(token == null || status == RemotePairingStatus.APPROVED) }
    override fun toString(): String =
        "RemotePairingResult(requestId=$requestId, status=$status, token=[REDACTED])"
}

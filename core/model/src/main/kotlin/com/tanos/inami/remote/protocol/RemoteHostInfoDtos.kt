package com.tanos.inami.remote.protocol

import kotlinx.serialization.Serializable

/**
 * What a host reports about itself to devices allowed diagnostics (G12). Counts and codes only: no addresses,
 * paths, device names or tokens.
 */
@Serializable
data class RemoteDiagnosticsDto(
    val protocolVersion: Int,
    val serverVersion: String,
    val libraryRevision: Long,
    val connectedDevices: Int,
    val activeTransfers: Int,
    val audioSessions: Int,
    /** The last failure the host itself caused (a 5xx), not a client's mistake. */
    val lastErrorCode: RemoteErrorCode? = null,
    val lastErrorAtMs: Long? = null,
)

/** A kind of online lookup a host can do (G07). */
@Serializable
enum class RemoteProviderKind { STREAMING, LYRICS, METADATA, TRANSLATION, SCROBBLING }

/** One online lookup a host can do (G07): a display name, what it's for, and whether it is on. */
@Serializable
data class RemoteProviderDto(val name: String, val kind: RemoteProviderKind, val enabled: Boolean) {
    init {
        require(name.isNotBlank() && name.length <= 64 && name.none(Char::isISOControl)) { "Invalid provider name" }
    }
}

/** Host songs for a file action (G08). */
@Serializable
data class RemoteSongIdsRequest(val songIds: List<String>) {
    init {
        require(songIds.size in 1..MAX_SONGS && songIds.all { it.isNotBlank() && it.length <= 128 }) { "Invalid song IDs" }
    }

    companion object {
        const val MAX_SONGS = 500
    }
}

/** The songs a file action changed (G08). */
@Serializable
data class RemoteFileActionResult(val songIds: List<String>)

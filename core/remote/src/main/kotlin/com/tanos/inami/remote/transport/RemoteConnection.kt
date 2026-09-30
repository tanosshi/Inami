package com.tanos.inami.remote.transport

import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.session.RemoteTarget

/**
 * Transport-level connection state. The session manager maps it to the user-facing
 * `InamiSession`; this type never drives UI directly.
 */
sealed interface RemoteConnectionState {
    data object Disconnected : RemoteConnectionState

    data class Connecting(val target: RemoteTarget) : RemoteConnectionState

    /** Authenticated, protocol-compatible and receiving live events. */
    data class Connected(val target: RemoteTarget) : RemoteConnectionState

    /** Connection failed or dropped. [code] explains why, e.g. HOST_OFFLINE or AUTH_REVOKED. */
    data class Lost(val target: RemoteTarget, val code: RemoteErrorCode) : RemoteConnectionState
}

/**
 * Opaque pairing credential for one host device (FOCUS §64). The token is only readable inside this
 * module (transport implementations and credential stores) and never appears in [toString].
 */
class RemoteCredential(
    val deviceId: String,
    internal val token: String,
) {
    init {
        require(deviceId.isNotBlank()) { "Credential device ID must not be blank" }
        require(token.isNotBlank()) { "Credential token must not be blank" }
    }

    override fun equals(other: Any?): Boolean =
        other is RemoteCredential && other.deviceId == deviceId && other.token == token

    override fun hashCode(): Int = 31 * deviceId.hashCode() + token.hashCode()

    override fun toString(): String = "RemoteCredential(deviceId=${deviceId.take(8)}…, token=[REDACTED])"
}

/**
 * Stores credentials in platform-protected or private app storage (FOCUS §64). Implementations must
 * never log tokens, export them in backups or place them in cache rows.
 */
interface RemoteCredentialStore {
    suspend fun load(deviceId: String): RemoteCredential?

    suspend fun save(credential: RemoteCredential)

    suspend fun delete(deviceId: String)
}

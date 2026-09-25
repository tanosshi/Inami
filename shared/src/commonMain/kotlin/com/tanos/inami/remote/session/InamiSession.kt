package com.tanos.inami.remote.session

/**
 * The single active UI session (FOCUS §9, §102). Connection state lives here instead of in
 * scattered booleans.
 *
 * Only [Local] and [RemoteConnected] accept commands. Every other remote state is browse-only:
 * playback, queue, playlist, favourite, download and metadata commands are not sent and never fall
 * back to the local player (FOCUS §28, §138).
 */
sealed interface InamiSession {
    val backendKey: BackendKey
    val allowsCommands: Boolean

    data class Local(override val backendKey: BackendKey.Local) : InamiSession {
        override val allowsCommands: Boolean get() = true
    }

    sealed interface Remote : InamiSession {
        val device: InamiDevice

        override val backendKey: BackendKey.Remote get() = device.backendKey

        override val allowsCommands: Boolean get() = false
    }

    data class Connecting(override val device: InamiDevice) : Remote

    /** Waiting for the host to approve. [verificationCode] is the optional 6-digit code shown on both devices. */
    data class Pairing(
        override val device: InamiDevice,
        val verificationCode: String?,
    ) : Remote {
        init {
            require(verificationCode == null || isPairingCode(verificationCode)) {
                "Pairing verification code must be 6 digits"
            }
        }
    }

    data class RemoteConnected(override val device: InamiDevice) : Remote {
        override val allowsCommands: Boolean get() = true
    }

    data class RemoteReconnecting(
        override val device: InamiDevice,
        val attempt: Int,
    ) : Remote {
        init {
            require(attempt >= 1) { "Reconnect attempt must start at 1" }
        }
    }

    /**
     * Host unreachable; cached library may be browsed and is labelled Offline (FOCUS §28, §134).
     * [hostStopped] means the host said it stopped sharing, rather than disappearing.
     */
    data class RemoteOfflineCache(override val device: InamiDevice, val hostStopped: Boolean = false) : Remote

    data class ConnectionFailed(
        override val device: InamiDevice,
        val reason: InamiSessionFailure,
    ) : Remote
}

/** Why a remote session could not be established or was ended. Mapped to plain user text by the UI. */
enum class InamiSessionFailure {
    INVALID_TARGET,
    HOST_OFFLINE,
    PAIRING_DENIED,
    PAIRING_EXPIRED,
    AUTH_REVOKED,
    /** The other device answered in a shape no Inami version uses. */
    PROTOCOL_INCOMPATIBLE,
    /** This device runs an older Inami than the other device supports. */
    UPDATE_REQUIRED,
    /** The other device runs an older Inami than this device supports. */
    HOST_UPDATE_REQUIRED,
    SERVER_BUSY,
    UNKNOWN,
}

private fun isPairingCode(code: String): Boolean = code.length == 6 && code.all { it in '0'..'9' }

/** A session action that could not start, with the reason the UI shows instead of a generic error. */
class RemoteSessionFailureException(val failure: InamiSessionFailure, val deviceName: String) :
    IllegalStateException(failure.name)

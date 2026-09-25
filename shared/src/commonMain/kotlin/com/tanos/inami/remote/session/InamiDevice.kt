package com.tanos.inami.remote.session

/**
 * A known Inami installation that this device can control.
 *
 * [id] is the remote installation ID and the only identity (FOCUS §98-100). [displayName] and the
 * last known endpoint are presentation/connection data and may change without creating a new device.
 * [lastConnectedEpochMs] is display data only; ordering always uses host revisions (FOCUS §113).
 */
data class InamiDevice(
    val id: String,
    val displayName: String,
    val platform: String,
    val lastHost: String? = null,
    val lastPort: Int? = null,
    val paired: Boolean = false,
    val lastConnectedEpochMs: Long? = null,
    val status: InamiDeviceStatus = InamiDeviceStatus.AVAILABLE,
    val knownPlaying: Boolean = false,
) {
    init {
        require(id.isNotBlank()) { "Device ID must not be blank" }
        require(lastPort == null || lastPort in RemoteTargetValidator.PORT_RANGE) {
            "Device port must be between 1 and 65535"
        }
    }

    val backendKey: BackendKey.Remote get() = BackendKey.Remote(id)

    val lastTarget: RemoteTarget?
        get() {
            val host = lastHost ?: return null
            val port = lastPort ?: return null
            return (RemoteTargetValidator.validate(host, port) as? RemoteTargetValidation.Valid)?.target
        }

    /** Address change for the same device ID: update the endpoint, never create a new device (FOCUS §99). */
    fun withEndpoint(target: RemoteTarget): InamiDevice = copy(lastHost = target.host, lastPort = target.port)
}

/** Device selector states (FOCUS §30). */
enum class InamiDeviceStatus {
    THIS_DEVICE,
    AVAILABLE,
    PAIRING,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    OFFLINE,
    /** Connected, but the other device narrowed what this device may do. */
    PERMISSION_CHANGED,
    /** This device must update Inami to connect. */
    UPDATE_REQUIRED,
    /** The other device must update Inami before this device can connect. */
    HOST_UPDATE_REQUIRED,
    PROTOCOL_INCOMPATIBLE,
    REVOKED,
}

package com.tanos.inami.feature.shell.settings.remote

import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import com.tanos.inami.model.RemoteSettings
import com.tanos.inami.remote.session.InamiSessionManager
import kotlinx.coroutines.flow.StateFlow

/**
 * What the "Allow this device to be controlled" section shows (FOCUS §53, §60). Built by the
 * platform host from its settings store and controller. It never carries a token or token hash.
 */
data class RemoteHostSettingsUiState(
    val settings: RemoteSettings = RemoteSettings(),
    val running: Boolean = false,
    /** LAN addresses other devices can use, e.g. `192.168.1.82`; shown with [port]. */
    val addresses: List<String> = emptyList(),
    val port: Int? = null,
    val connectedDevices: Int = 0,
    val error: String? = null,
    val discoveryError: String? = null,
    val pendingPairing: RemotePairingRequestUi? = null,
    val pairedDevices: List<RemotePairedDeviceUi> = emptyList(),
    /** Whether "Keep available in background" exists on this platform; otherwise the host runs only while the app is open. */
    val supportsBackgroundAvailability: Boolean = false,
)

/** A pairing request waiting for this device's decision; the code is shown on both devices. */
data class RemotePairingRequestUi(
    val requestId: String,
    val deviceName: String,
    val platform: String,
    val access: String,
    val code: String,
)

/** A device allowed to control this one (FOCUS §60). */
data class RemotePairedDeviceUi(
    val id: String,
    val name: String,
    val platform: String,
    val accessLevel: RemoteAccessLevel,
    val permissions: Set<RemotePermission>,
    val lastConnectedEpochMs: Long?,
    val revoked: Boolean,
    val connected: Boolean = false,
)

/**
 * Host side of the Remote settings page, implemented where hosting exists (Android). Every call
 * is a user action; failures throw and the page shows plain text.
 */
interface RemoteHostSettingsController {
    val state: StateFlow<RemoteHostSettingsUiState>

    suspend fun updateSettings(settings: RemoteSettings)

    /** Allows the pending request with the access it asked for (limited to Remote-safe permissions). */
    suspend fun approvePairing(requestId: String): Boolean

    suspend fun denyPairing(requestId: String)

    suspend fun rename(deviceId: String, name: String)

    suspend fun changeAccess(deviceId: String, level: RemoteAccessLevel, permissions: Set<RemotePermission>)

    /** Blocks the device's credential; the device stays listed as revoked until forgotten. */
    suspend fun revoke(deviceId: String)

    /** Removes the device and its credential entirely; it must pair again. */
    suspend fun forget(deviceId: String)
}

/**
 * Client side ("Control other devices"), implemented where this app can control others (desktop).
 * Target changes go through [sessionManager]; the two preferences belong to this device.
 */
interface RemoteClientSettingsController {
    val sessionManager: InamiSessionManager
    val thisDeviceName: String

    /** Reconnect to the last controlled device when Inami starts. */
    val restoreLastDevice: StateFlow<Boolean>

    /** Keep retrying in the background after a connection drops. */
    val reconnectAutomatically: StateFlow<Boolean>

    fun setRestoreLastDevice(enabled: Boolean)

    fun setReconnectAutomatically(enabled: Boolean)

    /** Nearby discovery runs only while the Remote settings page is visible (FOCUS §118). */
    fun setDiscoveryActive(active: Boolean)

    /** "Playing other libraries here" (D13); null where this device can't play other devices' songs. */
    val playHere: com.tanos.inami.remote.backend.playhere.PlayHereSettingsController? get() = null
}

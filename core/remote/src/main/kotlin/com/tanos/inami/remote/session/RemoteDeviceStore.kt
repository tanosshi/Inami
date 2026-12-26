package com.tanos.inami.remote.session

import com.tanos.inami.remote.protocol.RemoteCapabilities
import kotlinx.coroutines.flow.StateFlow

/**
 * Devices this installation knows, keyed by device ID (FOCUS §98-100). Never holds tokens: those
 * live only in the platform credential store.
 *
 * [capabilities] remembers what each host last shared so its cache can be browsed offline with the
 * same visibility; a revocation discovered later hides it again. [lastDeviceId] is the target to
 * restore at startup. [hostKeys] are the public identity keys pinned at pairing: a host must prove
 * it holds its key before this device's token is sent to it.
 */
data class RemoteDeviceRegistry(
    val devices: List<InamiDevice> = emptyList(),
    val lastDeviceId: String? = null,
    /** How [lastDeviceId] was used, so a restart keeps playing here instead of turning into a remote control. */
    val lastMode: RemoteSessionMode = RemoteSessionMode.CONTROL,
    val capabilities: Map<String, RemoteCapabilities> = emptyMap(),
    val hostKeys: Map<String, String> = emptyMap(),
    /** Protocol version each device reported when this device last connected to it. */
    val protocolVersions: Map<String, Int> = emptyMap(),
    /** What this device has saved of each device's library. */
    val cacheStates: Map<String, RemoteDeviceCacheState> = emptyMap(),
) {
    fun device(id: String): InamiDevice? = devices.firstOrNull { it.id == id }

    /** Inserts or replaces the device with [device]'s ID, keeping its position. */
    fun upsert(device: InamiDevice): RemoteDeviceRegistry {
        val index = devices.indexOfFirst { it.id == device.id }
        val updated = if (index < 0) devices + device else devices.toMutableList().also { it[index] = device }
        return copy(devices = updated)
    }

    fun remove(id: String): RemoteDeviceRegistry = copy(
        devices = devices.filterNot { it.id == id },
        lastDeviceId = lastDeviceId?.takeIf { it != id },
        capabilities = capabilities - id,
        hostKeys = hostKeys - id,
        protocolVersions = protocolVersions - id,
        cacheStates = cacheStates - id,
    )
}

/**
 * [complete] is false while a sync is unfinished or failed part way, so screens can say the saved
 * library may be missing items. [lastSyncedEpochMs] is the last time a sync finished.
 */
data class RemoteDeviceCacheState(val complete: Boolean, val lastSyncedEpochMs: Long? = null)

/**
 * Persists the [RemoteDeviceRegistry] in private app storage. Only identity, display, endpoint,
 * pairing flag, last-connected time and last capabilities are stored; runtime status is not.
 */
interface RemoteDeviceStore {
    suspend fun load(): RemoteDeviceRegistry

    suspend fun save(registry: RemoteDeviceRegistry)
}

/**
 * A nearby Inami host from a LAN advertisement (TXT `id`, `name`, `version`, `pairingRequired`).
 * Advertisements are untrusted hints: [id] only selects which saved credential may be offered, and
 * the authenticated bootstrap must report the same ID before anything is shown or stored.
 */
data class DiscoveredRemoteDevice(
    val id: String,
    val displayName: String,
    val platform: String,
    val target: RemoteTarget,
    /** Advertised protocol version, or null when the advertisement did not carry one. */
    val protocolVersion: Int? = null,
    val pairingRequired: Boolean = true,
) {
    init {
        require(id.isNotBlank() && id.none(Char::isWhitespace)) { "Discovered device ID must be non-empty without whitespace" }
    }
}

/**
 * Nearby-device source (desktop mDNS, Android NSD). [nearby] is the complete current list: a device
 * that disappears is simply absent from the next value. [start] and [stop] bound network activity
 * to when the device selector needs it.
 */
interface RemoteDiscovery {
    val nearby: StateFlow<List<DiscoveredRemoteDevice>>

    fun start() {}

    fun stop() {}
}

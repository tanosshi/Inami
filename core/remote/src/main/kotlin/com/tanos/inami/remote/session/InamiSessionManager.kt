package com.tanos.inami.remote.session

import kotlinx.coroutines.flow.StateFlow

/**
 * Owns which backend the shared UI receives (FOCUS §9). Every target change — device selector,
 * player overflow, startup restore — goes through this interface (FOCUS §128).
 *
 * Switching targets never pauses or stops playback on either device (FOCUS §10, §103). Only one
 * remote target is active at a time (FOCUS §102); switching cancels the previous target's
 * connection, reconnect and collector work.
 */
interface InamiSessionManager {
    val activeSession: StateFlow<InamiSession>

    /**
     * The one backend the shared UI reads from and commands (FOCUS §9, §24). Replaced as a whole on
     * every target change and always matches [activeSession]: a Remote session, including while it
     * pairs, connects or reconnects, exposes that device's cache-backed services, whose commands are
     * refused until connected. It never exposes the local player for a Remote session.
     */
    val activeServices: StateFlow<InamiBackendServices>

    /** Paired and discovered devices, keyed by device ID. Small list; never library content. */
    val knownDevices: StateFlow<List<InamiDevice>>

    /** Live retry preference; explicit connections and startup restore are separate choices. */
    val reconnectAutomatically: StateFlow<Boolean> get() = DEFAULT_RECONNECT
    fun setReconnectAutomatically(enabled: Boolean) {}

    suspend fun useLocalDevice()

    /**
     * Connects to a known device by its installation ID: [RemoteSessionMode.CONTROL] drives its player,
     * [RemoteSessionMode.PLAY_HERE] plays its library on this device (D1).
     */
    suspend fun connect(deviceId: String, mode: RemoteSessionMode = RemoteSessionMode.CONTROL)

    /** Manual connection to a validated host/port (FOCUS §57, §92). */
    suspend fun connect(target: RemoteTarget, mode: RemoteSessionMode = RemoteSessionMode.CONTROL)

    /** Leaves the remote session and returns to the local backend. Keeps credentials and cache. */
    suspend fun disconnectRemote()

    /** Client-side forget: removes saved credential, connection and cached data (FOCUS §66, §114). */
    suspend fun forgetDevice(deviceId: String)

    /** Removes cached library/artwork/lyrics for the device but keeps pairing (FOCUS §114). */
    suspend fun clearCachedData(deviceId: String)

    /** The protocol version [deviceId] reported the last time it connected, or null if never. */
    fun hostProtocolVersion(deviceId: String): Int? = null

    companion object {
        private val DEFAULT_RECONNECT: StateFlow<Boolean> = kotlinx.coroutines.flow.MutableStateFlow(true)
    }
}

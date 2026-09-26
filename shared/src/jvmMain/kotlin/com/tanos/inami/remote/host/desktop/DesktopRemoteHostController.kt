package com.tanos.inami.remote.host.desktop

import com.tanos.inami.feature.shell.settings.remote.RemoteHostSettingsController
import com.tanos.inami.feature.shell.settings.remote.RemoteHostSettingsUiState
import com.tanos.inami.feature.shell.settings.remote.RemotePairedDeviceUi
import com.tanos.inami.feature.shell.settings.remote.RemotePairingRequestUi
import com.tanos.inami.feature.shell.settings.remote.RemoteSettingsText
import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import com.tanos.inami.model.RemoteSettings
import com.tanos.inami.remote.auth.PairedClientRecord
import com.tanos.inami.remote.auth.PairedClientStore
import com.tanos.inami.remote.auth.RemoteHostKey
import com.tanos.inami.remote.auth.RemotePairingAccess
import com.tanos.inami.remote.auth.RemotePairingManager
import com.tanos.inami.remote.auth.RemotePairingPrompt
import com.tanos.inami.remote.auth.RemoteTokenRegistry
import com.tanos.inami.remote.protocol.RemoteClientPermissions
import com.tanos.inami.remote.server.RemoteHostServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Whether this PC is sharing right now, on which port, and with how many devices connected. */
data class DesktopRemoteHostStatus(val running: Boolean = false, val port: Int? = null, val connectedClients: Int = 0, val error: String? = null)

/**
 * This PC's "Share this device" (D9). The host runs only while Inami is open: it starts after the first frame
 * when it was left on, and [shutdown] stops it before the player is released and the database is closed.
 * Turned off, it creates no listener, journal, advertiser or pairing manager.
 */
class DesktopRemoteHostController(
    private val settingsStore: DesktopRemoteHostSettingsStore,
    private val deviceId: String,
    private val backend: () -> DesktopRemoteHostBackend,
    clientStore: PairedClientStore,
    private val hostKey: () -> RemoteHostKey,
    private val advertiser: DesktopRemoteAdvertiser,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val lanAddresses: () -> List<String> = { DesktopRemoteAdvertiser.lanAddresses().mapNotNull { it.hostAddress } },
) : RemoteHostSettingsController {
    private val lifecycle = Mutex()
    private val status = MutableStateFlow(DesktopRemoteHostStatus())
    private val connectedIds = MutableStateFlow<Set<String>>(emptySet())
    private val currentPrompt = MutableStateFlow<RemotePairingPrompt?>(null)
    /** The pairing request waiting for an answer, for the window's approval dialog. */
    val pendingPairing: StateFlow<RemotePairingPrompt?> = currentPrompt.asStateFlow()
    private val tokens = RemoteTokenRegistry(clientStore)
    private val waitingPrompts = ArrayDeque<RemotePairingPrompt>()
    @Volatile private var acceptingPairing = false
    private val pairingDelegate = lazy {
        RemotePairingManager(tokens, { backend().identity }, { prompt ->
            showPrompt(prompt)
            scope.launch {
                delay((prompt.challenge.expiresAtEpochMs - clock()).coerceAtLeast(0))
                clearPrompt(prompt.challenge.requestId)
            }
        })
    }
    private val pairing by pairingDelegate
    private var server: RemoteHostServer? = null
    private var journalJob: Job? = null
    private var clientJob: Job? = null
    private val enabled: Boolean get() = settingsStore.settings.value.enabled

    override val state: StateFlow<RemoteHostSettingsUiState> = combine(
        settingsStore.settings,
        status,
        currentPrompt,
        combine(tokens.clientSnapshots, connectedIds) { clients, connected -> clients.map { pairedDevice(it, it.client.id in connected) } },
        advertiser.error,
    ) { settings, status, prompt, clients, discoveryError ->
        RemoteHostSettingsUiState(
            settings = settings,
            running = status.running,
            addresses = if (status.running) lanAddresses() else emptyList(),
            port = status.port,
            connectedDevices = status.connectedClients,
            error = status.error,
            discoveryError = discoveryError,
            pendingPairing = prompt?.let(::pairingRequest),
            pairedDevices = clients,
            supportsBackgroundAvailability = false,
        )
    }.stateIn(scope, SharingStarted.Eagerly, RemoteHostSettingsUiState(settings = settingsStore.settings.value))

    /** Called once after the first frame; a host left on but not set to start with Inami is turned off. */
    suspend fun startIfConfigured() {
        val settings = settingsStore.settings.value
        if (settings.enabled && settings.startAutomatically) lifecycle.withLock { startServer(); updateDiscovery() }
        else if (settings.enabled) settingsStore.update(settings.copy(enabled = false))
    }

    override suspend fun updateSettings(settings: RemoteSettings) {
        lifecycle.withLock {
            val previous = settingsStore.settings.value
            settingsStore.update(settings.copy(keepAvailableInBackground = false))
            if (!settings.enabled) stopLocked()
            else {
                if (previous.port != settings.port) stopServer()
                startServer()
                updateDiscovery()
            }
        }
    }

    /** App exit: stops sharing without changing the setting, so it starts again next time. */
    suspend fun shutdown() = lifecycle.withLock { stopLocked() }

    private suspend fun startServer() {
        if (server?.boundPort != null) return
        val port = settingsStore.settings.value.port
        try {
            val instance = server ?: createServer()
            acceptingPairing = true
            val bound = instance.start(port = port)
            status.value = DesktopRemoteHostStatus(running = true, port = bound)
            clientJob = scope.launch {
                instance.eventHub?.connectedClientIds?.collect {
                    connectedIds.value = it
                    status.value = status.value.copy(connectedClients = it.size)
                }
            }
        } catch (cancelled: CancellationException) {
            cancelPairing()
            throw cancelled
        } catch (_: Exception) {
            cancelPairing()
            status.value = DesktopRemoteHostStatus(error = "Couldn't share on port $port. Another app may be using it")
        }
    }

    private suspend fun createServer(): RemoteHostServer {
        val (host, key) = withContext(Dispatchers.IO) { backend() to hostKey() }
        val instance = RemoteHostServer(host, tokens, pairing, hostKey = key, continuousJournal = true)
        journalJob = scope.launch(Dispatchers.Default) { instance.followChanges() }
        server = instance
        return instance
    }

    /** Stops the listener only; the journal keeps running until sharing is turned off. */
    private suspend fun stopServer() {
        cancelPairing()
        withContext(Dispatchers.IO) { advertiser.stop() }
        clientJob?.cancel()
        clientJob = null
        try {
            server?.stop()
        } finally {
            status.value = DesktopRemoteHostStatus()
            connectedIds.value = emptySet()
        }
    }

    private suspend fun stopLocked() {
        stopServer()
        journalJob?.cancel()
        journalJob = null
        server = null
    }

    private suspend fun updateDiscovery() = withContext(Dispatchers.IO) {
        val settings = settingsStore.settings.value
        val port = status.value.port
        if (settings.enabled && settings.discoveryEnabled && status.value.running && port != null) {
            advertiser.start(deviceId, settings.deviceName, port)
        } else advertiser.stop()
    }

    override suspend fun approvePairing(requestId: String): Boolean = withContext(Dispatchers.IO) {
        synchronized(this@DesktopRemoteHostController) {
            val prompt = currentPrompt.value?.takeIf { it.challenge.requestId == requestId }
            if (prompt == null || !enabled || !acceptingPairing) return@synchronized false
            // A prompt grants only the safe set; anything more is granted later from the device's settings.
            val permissions = RemoteClientPermissions(RemotePairingAccess.safePermissions(prompt))
            pairing.approve(requestId, prompt.challenge.code, prompt.requestedAccess, permissions)
                .also { if (it) clearPrompt(requestId) }
        }
    }

    override suspend fun denyPairing(requestId: String) {
        synchronized(this) {
            if (currentPrompt.value?.challenge?.requestId == requestId && pairing.deny(requestId)) clearPrompt(requestId)
        }
    }

    override suspend fun rename(deviceId: String, name: String) = withContext(Dispatchers.IO) {
        check(tokens.rename(deviceId, name)) { "Unknown device" }
    }

    override suspend fun changeAccess(deviceId: String, level: RemoteAccessLevel, permissions: Set<RemotePermission>) =
        withContext(Dispatchers.IO) {
            // Only Custom carries individual grants, and never more than the Remote-safe set.
            val granted = if (level == RemoteAccessLevel.CUSTOM) permissions intersect RemoteSettingsText.CUSTOM_PERMISSIONS.toSet() else emptySet()
            check(tokens.changeAccess(deviceId, level, RemoteClientPermissions(granted))) { "Unknown device" }
        }

    override suspend fun revoke(deviceId: String) = withContext(Dispatchers.IO) { check(tokens.revoke(deviceId)) { "Unknown device" } }

    override suspend fun forget(deviceId: String) = withContext(Dispatchers.IO) { check(tokens.forget(deviceId)) { "Unknown device" } }

    /** New requests wait their turn; they cannot replace a request the user is reviewing. */
    @Synchronized private fun showPrompt(prompt: RemotePairingPrompt) {
        if (!enabled || !acceptingPairing) {
            pairing.deny(prompt.challenge.requestId)
            return
        }
        val now = clock()
        if (prompt.challenge.expiresAtEpochMs <= now) return
        if (!settingsStore.settings.value.requirePairingApproval) {
            // The user turned approval off (after a warning): only the safe set is granted, as from a prompt.
            pairing.approve(prompt.challenge.requestId, prompt.challenge.code, prompt.requestedAccess,
                RemoteClientPermissions(RemotePairingAccess.safePermissions(prompt)))
            return
        }
        waitingPrompts.removeAll { it.challenge.expiresAtEpochMs <= now }
        currentPrompt.value?.takeIf { it.challenge.expiresAtEpochMs <= now }?.let { clearPrompt(it.challenge.requestId) }
        if (currentPrompt.value == null) currentPrompt.value = prompt else waitingPrompts.addLast(prompt)
    }

    /** Removes an answered or expired request and shows the next one still waiting. */
    @Synchronized private fun clearPrompt(requestId: String) {
        val now = clock()
        waitingPrompts.removeAll { it.challenge.requestId == requestId || it.challenge.expiresAtEpochMs <= now }
        val shown = currentPrompt.value
        if (shown?.challenge?.requestId != requestId && shown != null && shown.challenge.expiresAtEpochMs > now) return
        currentPrompt.value = if (enabled && acceptingPairing) waitingPrompts.removeFirstOrNull() else null
    }

    @Synchronized private fun cancelPairing() {
        acceptingPairing = false
        if (pairingDelegate.isInitialized()) pairingDelegate.value.cancelAll()
        waitingPrompts.clear()
        currentPrompt.value = null
    }

    private fun pairingRequest(prompt: RemotePairingPrompt) = RemotePairingRequestUi(
        requestId = prompt.challenge.requestId,
        deviceName = prompt.client.name.filterNot(Char::isISOControl),
        platform = prompt.client.platform.name,
        access = RemotePairingAccess.describe(prompt),
        code = prompt.challenge.code,
    )

    private fun pairedDevice(record: PairedClientRecord, connected: Boolean) = RemotePairedDeviceUi(
        id = record.client.id,
        name = record.client.name.filterNot(Char::isISOControl),
        platform = record.client.platform.name,
        accessLevel = record.accessLevel,
        permissions = record.permissions.granted,
        lastConnectedEpochMs = record.lastConnectedEpochMs,
        revoked = record.revoked,
        connected = connected && !record.revoked,
    )
}

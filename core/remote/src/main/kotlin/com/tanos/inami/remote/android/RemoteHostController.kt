package com.tanos.inami.remote.android

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.tanos.inami.model.*
import com.tanos.inami.remote.auth.*
import com.tanos.inami.remote.protocol.*
import com.tanos.inami.remote.server.RemoteHostServer
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class RemoteHostStatus(val running: Boolean = false, val port: Int? = null, val connectedClients: Int = 0, val error: String? = null)

/** All Remote work is owned here and torn down when the hard access toggle is OFF. */
@Singleton
class RemoteHostController @Inject constructor(
    @ApplicationContext private val context: Context,
    val settingsStore: RemoteSettingsStore,
    private val backend: Lazy<AndroidRemoteHostBackend>,
    clientStore: AndroidPairedClientStore,
    private val discovery: AndroidRemoteNsd,
    private val pairingNotifications: RemotePairingNotifications,
    private val hostKeys: AndroidRemoteHostKeyStore,
) {
    private val lifecycle = Mutex()
    private val currentStatus = MutableStateFlow(RemoteHostStatus())
    val status = currentStatus.asStateFlow()
    private val connectedIds = MutableStateFlow<Set<String>>(emptySet())
    val connectedClientIds: StateFlow<Set<String>> = connectedIds.asStateFlow()
    private val currentPrompt = MutableStateFlow<RemotePairingPrompt?>(null)
    val pendingPairing = currentPrompt.asStateFlow()
    val discoveryError = discovery.error
    val tokens = RemoteTokenRegistry(clientStore)
    val clients = tokens.clientSnapshots
    private val waitingPrompts = ArrayDeque<RemotePairingPrompt>()
    @Volatile private var acceptingPairing = false
    private val pairingDelegate = lazy {
        RemotePairingManager(tokens, { backend.get().identity }, { prompt ->
            showPrompt(prompt)
            runtimeScope?.launch {
                delay((prompt.challenge.expiresAtEpochMs - System.currentTimeMillis()).coerceAtLeast(0))
                clearPrompt(prompt.challenge.requestId)
            }
        })
    }
    private val pairing by pairingDelegate
    @Volatile private var runtimeScope: CoroutineScope? = null
    /** Kept while Remote access is on so a background stop and restart keeps every client's change cursor. */
    private var server: RemoteHostServer? = null
    private var journalJob: Job? = null
    private var clientJob: Job? = null
    private var backgroundJob: Job? = null
    private var callbacksRegistered = false
    private var startedActivities = 1 // Startup hook runs after the first Activity's first frame.
    @Volatile private var foreground = true
    val enabled: Boolean get() = settingsStore.settings.value.enabled

    /** Called once after the first frame. OFF creates no scope, observer, listener or service. */
    suspend fun startIfConfigured() {
        if (!com.tanos.inami.remote.RemoteFeatures.ENABLED) return
        val settings = settingsStore.settings.value
        if (settings.enabled && settings.startAutomatically) start()
        else if (settings.enabled) settingsStore.update(settings.copy(enabled = false))
    }

    suspend fun updateSettings(settings: RemoteSettings) {
        if (!com.tanos.inami.remote.RemoteFeatures.ENABLED) return
        lifecycle.withLock {
            val previous = settingsStore.settings.value
            settingsStore.update(settings)
            if (!settings.enabled) stopLocked()
            else {
                ensureRuntime()
                if (previous.port != settings.port) stopServer()
                if (foreground || settings.keepAvailableInBackground) startServer()
                else stopServer()
                updateBackgroundService()
            }
        }
    }

    suspend fun start() = lifecycle.withLock {
        if (!com.tanos.inami.remote.RemoteFeatures.ENABLED || !enabled) return@withLock
        ensureRuntime()
        if (foreground || settingsStore.settings.value.keepAvailableInBackground) startServer()
        updateBackgroundService()
    }

    suspend fun stop() = lifecycle.withLock {
        settingsStore.update(settingsStore.settings.value.copy(enabled = false))
        stopLocked()
    }

    private suspend fun ensureRuntime() {
        if (runtimeScope == null) runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        if (!callbacksRegistered) withContext(Dispatchers.Main.immediate) {
            startedActivities = 1
            foreground = true
            (context.applicationContext as Application).registerActivityLifecycleCallbacks(callbacks)
            callbacksRegistered = true
        }
    }

    private suspend fun startServer() {
        if (server?.boundPort != null) return
        try {
            val instance = server ?: createServer()
            acceptingPairing = true
            val port = instance.start(port = settingsStore.settings.value.port)
            currentStatus.value = RemoteHostStatus(running = true, port = port)
            clientJob = runtimeScope?.launch {
                instance.eventHub?.connectedClientIds?.collect {
                    connectedIds.value = it
                    currentStatus.value = currentStatus.value.copy(connectedClients = it.size)
                }
            }
        } catch (cancelled: CancellationException) { cancelPairing(); throw cancelled }
        catch (_: Exception) { cancelPairing(); currentStatus.value = RemoteHostStatus(error = "Unable to start Remote access") }
    }

    private suspend fun createServer(): RemoteHostServer {
        val host = withContext(Dispatchers.Main.immediate) { backend.get() }
        val key = withContext(Dispatchers.IO) { hostKeys.key() }
        val instance = RemoteHostServer(host, tokens, pairing, hostKey = key, continuousJournal = true)
        journalJob = runtimeScope?.launch(Dispatchers.Default) { instance.followChanges() }
        server = instance
        return instance
    }

    /** Stops the listener only; the journal keeps running until Remote access is turned off. */
    private suspend fun stopServer() {
        cancelPairing()
        discovery.stop()
        clientJob?.cancel(); clientJob = null
        try { server?.stop() }
        finally {
            currentStatus.value = RemoteHostStatus()
            connectedIds.value = emptySet()
        }
    }

    private suspend fun stopLocked() {
        backgroundJob?.cancel(); backgroundJob = null
        stopServer()
        journalJob?.cancel(); journalJob = null
        server = null
        context.stopService(Intent(context, RemoteHostService::class.java))
        if (callbacksRegistered) withContext(Dispatchers.Main.immediate) {
            (context.applicationContext as Application).unregisterActivityLifecycleCallbacks(callbacks)
            callbacksRegistered = false
        }
        runtimeScope?.cancel(); runtimeScope = null
    }

    private fun updateBackgroundService() {
        updateDiscovery()
        val intent = Intent(context, RemoteHostService::class.java)
        if (enabled && settingsStore.settings.value.keepAvailableInBackground && currentStatus.value.running) {
            try { context.startForegroundService(intent) }
            catch (_: Exception) { currentStatus.value = currentStatus.value.copy(error = "Background availability could not be started") }
        } else context.stopService(intent)
    }

    suspend fun revoke(clientId: String) = withContext(Dispatchers.IO) { tokens.revoke(clientId) }
    suspend fun forget(clientId: String) = withContext(Dispatchers.IO) { tokens.forget(clientId) }
    suspend fun rename(clientId: String, name: String) = withContext(Dispatchers.IO) { tokens.rename(clientId, name) }
    suspend fun changeAccess(clientId: String, level: RemoteAccessLevel, permissions: RemoteClientPermissions) =
        withContext(Dispatchers.IO) { tokens.changeAccess(clientId, level, permissions) }
    suspend fun approve(requestId: String, code: String, level: RemoteAccessLevel, permissions: RemoteClientPermissions): Boolean =
        withContext(Dispatchers.IO) {
            synchronized(this@RemoteHostController) {
                if (!enabled || !acceptingPairing || currentPrompt.value?.challenge?.requestId != requestId)
                    return@synchronized false
                pairing.approve(requestId, code, level, permissions).also { if (it) clearPrompt(requestId) }
            }
        }

    @Synchronized fun deny(requestId: String): Boolean =
        if (currentPrompt.value?.challenge?.requestId != requestId) false
        else pairing.deny(requestId).also { if (it) clearPrompt(requestId) }

    suspend fun approveRequested(requestId: String, code: String): Boolean {
        val prompt = currentPrompt.value?.takeIf { it.challenge.requestId == requestId } ?: return false
        val safe = com.tanos.inami.remote.host.RemoteAccessPolicy.permissionsFor(prompt.requestedAccess, prompt.requestedPermissions) intersect SAFE_PAIRING_PERMISSIONS
        return approve(requestId, code, prompt.requestedAccess, RemoteClientPermissions(safe))
    }

    /** Called after the notification permission result; in-app approval is always available. */
    @Synchronized fun refreshPairingNotification() { currentPrompt.value?.let(pairingNotifications::show) }

    /** New peers wait their turn; they cannot dismiss a request the user is currently reviewing. */
    @Synchronized private fun showPrompt(prompt: RemotePairingPrompt) {
        if (!enabled || !acceptingPairing) { pairing.deny(prompt.challenge.requestId); return }
        val now = System.currentTimeMillis()
        if (prompt.challenge.expiresAtEpochMs <= now) return
        if (!settingsStore.settings.value.requirePairingApproval) {
            // The user turned approval off (after a warning): only the safe set is granted, as from a prompt.
            pairing.approve(prompt.challenge.requestId, prompt.challenge.code, prompt.requestedAccess,
                RemoteClientPermissions(RemotePairingAccess.safePermissions(prompt)))
            return
        }
        waitingPrompts.removeAll { it.challenge.expiresAtEpochMs <= now }
        currentPrompt.value?.takeIf { it.challenge.expiresAtEpochMs <= now }?.let { clearPrompt(it.challenge.requestId) }
        if (currentPrompt.value == null) {
            currentPrompt.value = prompt
            pairingNotifications.show(prompt)
        } else {
            // RemotePairingManager already bounds all pending requests to twenty.
            waitingPrompts.addLast(prompt)
        }
    }

    /** Removes an answered/expired request and advances the FIFO past any expired entries. */
    @Synchronized private fun clearPrompt(requestId: String) {
        val now = System.currentTimeMillis()
        waitingPrompts.removeAll { it.challenge.requestId == requestId || it.challenge.expiresAtEpochMs <= now }
        val shown = currentPrompt.value
        if (shown?.challenge?.requestId != requestId && shown != null && shown.challenge.expiresAtEpochMs > now) return
        currentPrompt.value = if (enabled && acceptingPairing) waitingPrompts.removeFirstOrNull() else null
        currentPrompt.value?.let(pairingNotifications::show) ?: pairingNotifications.cancel()
    }

    /** Also covers a failed start with no server reference; OFF never initializes the pairing manager. */
    @Synchronized private fun cancelPairing() {
        acceptingPairing = false
        if (pairingDelegate.isInitialized()) pairingDelegate.value.cancelAll()
        waitingPrompts.clear()
        currentPrompt.value = null
        pairingNotifications.cancel()
    }

    private fun updateDiscovery() {
        val settings = settingsStore.settings.value
        val port = currentStatus.value.port
        if (settings.enabled && settings.discoveryEnabled && currentStatus.value.running && port != null)
            discovery.start(settingsStore.deviceId, settings.deviceName, port)
        else discovery.stop()
    }

    private val callbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) {
            startedActivities++
            foreground = true
            backgroundJob?.cancel()
            runtimeScope?.launch { start() }
        }
        override fun onActivityStopped(activity: Activity) {
            startedActivities = (startedActivities - 1).coerceAtLeast(0)
            if (startedActivities == 0) {
                foreground = false
                backgroundJob = runtimeScope?.launch {
                    delay(500) // Configuration changes can replace the Activity immediately.
                    lifecycle.withLock {
                        if (!foreground && !settingsStore.settings.value.keepAvailableInBackground) stopServer()
                    }
                }
            }
        }
        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }
}

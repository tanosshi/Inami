package com.tanos.inami.remote.session

import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.remote.backend.RemoteArtworkFileStore
import com.tanos.inami.remote.backend.RemoteArtworkRepository
import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.cache.RemoteCacheStore
import com.tanos.inami.remote.protocol.RemoteBootstrap
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteClientInfo
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemoteEventEnvelope
import com.tanos.inami.remote.protocol.RemoteEventTypes
import com.tanos.inami.remote.protocol.RemotePairingRequest
import com.tanos.inami.remote.protocol.RemotePairingResult
import com.tanos.inami.remote.protocol.RemotePairingStatus
import com.tanos.inami.remote.protocol.RemoteProtocol
import com.tanos.inami.remote.protocol.RemoteProtocolCompatibility
import com.tanos.inami.remote.diagnostics.RemoteLog
import com.tanos.inami.remote.protocol.narrows
import com.tanos.inami.remote.backend.playhere.PlayHereSettings
import com.tanos.inami.remote.backend.playhere.PlaybackSource
import com.tanos.inami.remote.backend.playhere.PlaybackSourceProvider
import com.tanos.inami.remote.backend.playhere.RemotePlaybackSourceResolver
import com.tanos.inami.remote.backend.playhere.RemoteSavedCopies
import com.tanos.inami.remote.backend.playhere.SaveFromDeviceProvider
import com.tanos.inami.remote.backend.playhere.SavedCopyProvider
import com.tanos.inami.remote.backend.playhere.StreamFromDeviceProvider
import com.tanos.inami.remote.sync.RemoteSyncAction
import com.tanos.inami.remote.sync.RemoteSyncCoordinator
import com.tanos.inami.remote.sync.RemoteSyncProgress
import com.tanos.inami.remote.sync.RemoteSyncSummary
import com.tanos.inami.remote.transport.RemoteConnectionState
import com.tanos.inami.remote.transport.RemoteCredential
import com.tanos.inami.remote.transport.RemoteCredentialStore
import com.tanos.inami.remote.transport.RemoteResult
import com.tanos.inami.remote.transport.RemoteTransport
import kotlin.concurrent.Volatile
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Default [InamiSessionManager] (FOCUS §9-10, §24, §57-67, §98-103, §114, §128).
 *
 * - One active target. Every switch cancels the previous target's pairing, connect, reconnect, sync
 *   and event work, then publishes the new target before releasing the old services and closing the
 *   old connection. Nothing here ever pauses or stops playback on either device.
 * - Connect: validated [RemoteTarget] -> authenticated connect (protocol and device-ID checks) ->
 *   [RemoteSyncCoordinator] sync. A target without a saved credential pairs first: the 6-digit code
 *   is published in [InamiSession.Pairing], a fresh client secret proves possession while polling,
 *   and the credential is saved only after the host approves with the expected device ID.
 * - Connection loss starts the single reconnect loop ([ReconnectBackoff]); the cache stays browsable
 *   meanwhile and becomes [InamiSession.RemoteOfflineCache] when the host stays away. Revocation stops
 *   reconnecting and all session work, closes the connection, deletes the useless credential, hides
 *   shared content and keeps the cache.
 * - Devices are keyed by ID: a new address or name updates the same registry entry, credential and
 *   cache namespace. Discovered endpoints are persisted only after an authenticated connection.
 *
 * Manager state is confined to one coroutine at a time; target changes are serialized, and every
 * session step re-checks after each suspension that its target is still current and not ended.
 * Tokens never leave the credential store and the transport, and nothing here logs.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultInamiSessionManager(
    private val local: LocalBackendServices,
    private val client: RemoteClientInfo,
    private val cache: RemoteCacheStore,
    private val credentials: RemoteCredentialStore,
    private val deviceStore: RemoteDeviceStore,
    private val artworkFiles: RemoteArtworkFileStore,
    /** A new transport per remote session, so no event or state of one device reaches another. */
    private val transportFactory: () -> RemoteTransport,
    /** Cryptographically random pairing possession proof; called once per pairing request. */
    private val newClientSecret: () -> String,
    private val wallClockMs: () -> Long,
    /** The clock local players sample positions with, so Remote position samples compare with local ones. */
    private val monotonicClockMs: () -> Long,
    private val discovery: RemoteDiscovery? = null,
    private val targetLanguage: Flow<String> = flowOf(""),
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val newBackoff: () -> ReconnectBackoff = { ReconnectBackoff() },
    private val pairingPollIntervalMs: Long = DEFAULT_PAIRING_POLL_INTERVAL_MS,
    private val pairingTimeoutMs: Long = DEFAULT_PAIRING_TIMEOUT_MS,
    /**
     * Where Play here finds audio on this platform (this device's copy, saved copies, online). Streaming
     * from the device is always added; the settings decide the order and fallback (D3).
     */
    private val playHereProviders: (RemoteBackendContext, deviceName: () -> String) -> Map<PlaybackSource, PlaybackSourceProvider> =
        { _, _ -> emptyMap() },
    private val playHereSettings: () -> PlayHereSettings = { PlayHereSettings() },
    /** Songs saved from other devices (D5); forgetting a device removes its saved copies. */
    private val savedCopies: RemoteSavedCopies? = null,
) : InamiSessionManager, AutoCloseable {
    /** The mode the user chose for the device being connected or paired. */
    @Volatile private var requestedMode = RemoteSessionMode.CONTROL
    init {
        require(pairingPollIntervalMs > 0 && pairingTimeoutMs >= pairingPollIntervalMs) { "Invalid pairing timing" }
    }

    private val confined = dispatcher.limitedParallelism(1)

    /** Only failures of the current target's work mark it failed; late failures of an old target are ignored. */
    private val failures: CoroutineExceptionHandler = CoroutineExceptionHandler { context, _ ->
        val marker = context[SessionMarker]
        if (marker != null) scope.launch { onUnexpectedFailure(marker.generation) }
    }
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + confined + failures)
    private val switchLock = Mutex()
    private val saveLock = Mutex()

    private val session = MutableStateFlow<InamiSession>(InamiSession.Local(local.key))
    override val activeSession: StateFlow<InamiSession> = session.asStateFlow()

    private val services = MutableStateFlow<InamiBackendServices>(local)
    override val activeServices: StateFlow<InamiBackendServices> = services.asStateFlow()

    private val registry = MutableStateFlow(RemoteDeviceRegistry())
    private val nearby: StateFlow<List<DiscoveredRemoteDevice>> = discovery?.nearby ?: MutableStateFlow(emptyList())
    private val active = MutableStateFlow<RemoteRuntime?>(null)
    private val reconnectLoops = MutableStateFlow(0)
    private val retryEnabled = MutableStateFlow(true)
    override val reconnectAutomatically: StateFlow<Boolean> = retryEnabled.asStateFlow()

    override fun setReconnectAutomatically(enabled: Boolean) {
        retryEnabled.value = enabled
        scope.launch {
            switchLock.withLock {
                val runtime = active.value ?: return@withLock
                if (!isLive(runtime)) return@withLock
                if (!retryEnabled.value) {
                    if (session.value !is InamiSession.RemoteReconnecting && session.value !is InamiSession.RemoteOfflineCache) return@withLock
                    runtime.reconnectJob?.cancelAndJoin()
                    runtime.reconnectJob = null
                    if (!runtime.established) {
                        runtime.transport.disconnect()
                        publish(runtime, InamiSession.RemoteOfflineCache(runtime.device.withStatus(InamiDeviceStatus.OFFLINE), mode = runtime.mode))
                    }
                } else if (!runtime.established && runtime.device.paired &&
                    session.value is InamiSession.RemoteOfflineCache) {
                    startReconnect(runtime, offline = true)
                }
            }
        }
    }

    /** Playing state of paired, inactive nearby devices, read while the selector is open. */
    private val peeked = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private var peekJob: Job? = null
    private val peekTransport by lazy { transportFactory() }

    override fun hostProtocolVersion(deviceId: String): Int? = registry.value.protocolVersions[deviceId]

    override val knownDevices: StateFlow<List<InamiDevice>> =
        combine(registry, nearby, session, activePlaying(), peeked) { known, found, current, playing, others ->
            merge(known, found, current, playing, others)
        }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Sync progress of the active Remote device, for the first-sync indicator (FOCUS §111). */
    val syncProgress: StateFlow<RemoteSyncProgress> =
        active.flatMapLatest { it?.coordinator?.progress ?: flowOf(RemoteSyncProgress.Idle) }
            .stateIn(scope, SharingStarted.Eagerly, RemoteSyncProgress.Idle)

    /** Running reconnect loops; at most one. Exposed for tests. */
    internal val activeReconnectLoops: StateFlow<Int> = reconnectLoops.asStateFlow()

    @Volatile private var sessionJob: Job? = null
    @Volatile private var pairingTransport: RemoteTransport? = null
    @Volatile private var pairingServices: RemoteBackendServices? = null
    private var generation = 0L
    private var loaded = false
    private var persistRegistry = true
    private var started = false

    /** Set as soon as the user picks a target; automatic restoration never overrides that choice. */
    @Volatile private var userSelected = false

    /**
     * Loads known devices and, when [restoreLastTarget], reconnects in the background to the last
     * remote target if it is still paired with a saved credential (FOCUS §101). A revoked or unpaired
     * last target stays unselected: pairing only ever starts from an explicit user choice. A target
     * the user picks before restoration completes wins, including while the credential is loading.
     * Call after the first frame; it never waits for the network.
     */
    fun start(restoreLastTarget: Boolean = true) {
        scope.launch {
            exclusive {
                val first = !started
                started = true
                if (!first || !restoreLastTarget || userSelected) return@exclusive
                val last = registry.value.lastDeviceId?.let { registry.value.device(it) }
                if (last == null || !last.paired) return@exclusive
                val credential = credentials.load(last.id) ?: return@exclusive
                // Selecting and restoring happen under the same lock hold, re-checked after every suspension.
                if (userSelected) return@exclusive
                val release = teardown()
                launchRemote(newSessionScope(), last, credential, nearbyDevice(last.id)?.target, transportFactory(), release)
            }
        }
    }

    /** Whether this device's own player is playing, for the selector's This device row. Created on first use. */
    val localPlaying: StateFlow<Boolean> by lazy {
        local.playback.state.map { it.isPlaying }.distinctUntilChanged().stateIn(scope, SharingStarted.WhileSubscribed(), false)
    }

    /** Starts or stops nearby discovery, e.g. while the device selector is open. */
    fun setDiscoveryActive(enabled: Boolean) {
        peekJob?.cancel()
        peekJob = null
        if (enabled) {
            discovery?.start()
            peekJob = scope.launch { peekNearbyPlayback() }
        } else {
            discovery?.stop()
            peeked.value = emptyMap()
        }
    }

    /**
     * Reads, once per appearance, whether each paired device answering nearby is playing. Only devices
     * with a pinned identity key are asked, so no token goes to an unverified address.
     */
    private suspend fun peekNearbyPlayback(): Unit = coroutineScope {
        val asked = HashSet<String>()
        nearby.collect { found ->
            val activeId = active.value?.deviceId
            for (announced in found) {
                val id = announced.id
                if (id == activeId || !asked.add(id)) continue
                val device = registry.value.device(id)?.takeIf { it.paired } ?: continue
                val key = registry.value.hostKeys[id] ?: continue
                launch {
                    val credential = credentials.load(device.id) ?: return@launch
                    val result = withTimeoutOrNull(PEEK_TIMEOUT_MS) { peekTransport.peekPlayback(announced.target, credential, key) }
                    if (result is RemoteResult.Success) peeked.update { it + (id to result.value.playing) }
                }
            }
        }
    }

    override suspend fun useLocalDevice() {
        userSelected = true
        exclusive {
            val leavingPlayHere = (session.value as? InamiSession.Remote)?.mode == RemoteSessionMode.PLAY_HERE
            val release = teardown()
            publishLocal()
            release()
            // The other device's songs can't play without it; only those already on this phone stay queued.
            if (leavingPlayHere) local.playback.removeRemoteSongs()
            if (registry.value.lastDeviceId != null) updateRegistry { it.copy(lastDeviceId = null) }
        }
    }

    override suspend fun disconnectRemote() = useLocalDevice()

    override suspend fun connect(deviceId: String, mode: RemoteSessionMode) {
        userSelected = true
        exclusive {
            val current = session.value
            if (current is InamiSession.Remote && current.device.id == deviceId && current.mode == mode &&
                current.isInProgress()) return@exclusive
            requestedMode = mode
            val known = registry.value.device(deviceId)
            val found = nearbyDevice(deviceId)
            val credential = if (known != null && known.paired) credentials.load(deviceId) else null
            val lastTarget = known?.lastTarget
            when {
                known != null && credential != null -> {
                    val release = teardown()
                    launchRemote(newSessionScope(), known, credential, found?.target, transportFactory(), release, mode)
                }
                found != null -> {
                    val release = teardown()
                    val hint = known ?: InamiDevice(found.id, displayName(found.displayName, found.id), found.platform)
                    launchPairing(found.target, hint, release)
                }
                lastTarget != null -> {
                    val release = teardown()
                    launchPairing(lastTarget, known, release)
                }
                // Unknown and not nearby: nothing to connect to. The current session stays, and the
                // caller gets a reason instead of waiting on an attempt that never starts.
                else -> throw RemoteSessionFailureException(InamiSessionFailure.HOST_OFFLINE, known?.displayName ?: deviceId)
            }
        }
    }

    override suspend fun connect(target: RemoteTarget) {
        userSelected = true
        exclusive {
            requestedMode = RemoteSessionMode.CONTROL
            val known = registry.value.devices.firstOrNull { it.paired && it.lastTarget == target }
            val current = session.value
            if (known != null && current is InamiSession.Remote && current.device.id == known.id && current.isInProgress()) return@exclusive
            val credential = known?.let { credentials.load(it.id) }
            val release = teardown()
            if (known != null && credential != null) {
                launchRemote(newSessionScope(), known, credential, target, transportFactory(), release)
            } else {
                // A manual address may belong to any device: the host reports the ID when it approves.
                launchPairing(target, hint = null, release)
            }
        }
    }

    override suspend fun forgetDevice(deviceId: String) {
        userSelected = true
        exclusive {
            val current = session.value
            if (active.value?.deviceId == deviceId || current is InamiSession.Remote && current.device.id == deviceId) {
                val release = teardown()
                publishLocal()
                release()
            }
            credentials.delete(deviceId)
            val artwork = cache.clearDevice(deviceId)
            updateRegistry { it.remove(deviceId) }
            deleteArtwork(artwork)
            savedCopies?.clear(deviceId)
            cache.dao.clearPlayReports(deviceId)
        }
    }

    override suspend fun clearCachedData(deviceId: String) {
        exclusive {
            deleteArtwork(cache.clearDevice(deviceId))
            updateRegistry { it.copy(cacheStates = it.cacheStates - deviceId) }
            val runtime = active.value
            // A connected device re-snapshots at once, so its screens refill from the host.
            if (runtime != null && runtime.deviceId == deviceId && runtime.established) runtime.work.launch { refresh(runtime) }
        }
    }

    /** App exit: cancels every job and closes the connection. Never pauses host playback. */
    override fun close() {
        val runtime = active.value
        val pairing = pairingTransport
        val inert = pairingServices
        scope.cancel()
        runtime?.services?.release()
        inert?.release()
        closedServices = listOfNotNull(runtime?.services, inert)
        val transports = listOfNotNull(runtime?.transport, pairing)
        if (transports.isNotEmpty()) {
            CoroutineScope(dispatcher).launch {
                transports.forEach { withTimeoutOrNull(DISCONNECT_TIMEOUT_MS) { it.disconnect() } }
            }
        }
    }

    @Volatile private var closedServices: List<RemoteBackendServices> = emptyList()

    /** After [close]: returns once no Remote work can still touch the cache database. */
    suspend fun awaitClosed() {
        scope.coroutineContext[Job]?.join()
        closedServices.forEach { it.awaitReleased() }
    }

    // Target switching.

    private suspend fun <T> exclusive(block: suspend () -> T): T {
        currentCoroutineContext().ensureActive()
        // Once accepted, switching belongs to the manager. Closing a dialog only cancels its wait;
        // it cannot interrupt the handoff between cancelling the old runtime and publishing the next.
        return scope.async {
            switchLock.withLock {
                ensureLoaded()
                block()
            }
        }.await()
    }

    private suspend fun ensureLoaded() {
        if (loaded) return
        val stored = try {
            deviceStore.load()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // The registry could not be read (not merely corrupt: the store returns empty for that).
            // Work from memory this run and never overwrite a file that may still be intact.
            persistRegistry = false
            RemoteDeviceRegistry()
        }
        registry.value = stored.copy(
            devices = stored.devices.distinctBy { it.id }.map { it.copy(status = InamiDeviceStatus.AVAILABLE, knownPlaying = false) },
        )
        loaded = true
    }

    private fun newSessionScope(): CoroutineScope {
        generation++
        val job = SupervisorJob(scope.coroutineContext[Job])
        sessionJob = job
        return CoroutineScope(scope.coroutineContext + job + SessionMarker(generation))
    }

    /**
     * Cancels and awaits all work of the current target. The caller publishes the next target first
     * and then runs the returned release, so the UI never holds released or foreign services.
     */
    private suspend fun teardown(): () -> Unit {
        sessionJob?.let {
            it.cancel()
            it.join()
        }
        sessionJob = null
        val runtime = active.value
        active.value = null
        val pairing = pairingTransport
        pairingTransport = null
        val inert = pairingServices
        pairingServices = null
        return {
            runtime?.services?.release()
            inert?.release()
            listOfNotNull(runtime?.transport, pairing).forEach { disconnectLater(it) }
        }
    }

    private fun publishLocal() {
        services.value = local
        session.value = InamiSession.Local(local.key)
    }

    private fun disconnectLater(transport: RemoteTransport) {
        scope.launch { withTimeoutOrNull(DISCONNECT_TIMEOUT_MS) { transport.disconnect() } }
    }

    // Remote session.

    private inner class RemoteRuntime(
        initial: InamiDevice,
        val transport: RemoteTransport,
        val work: CoroutineScope,
        val mode: RemoteSessionMode = RemoteSessionMode.CONTROL,
    ) {
        val deviceId: String = initial.id
        var device: InamiDevice = initial.withStatus(InamiDeviceStatus.AVAILABLE)
        val capabilities = MutableStateFlow(registry.value.capabilities[deviceId] ?: RemoteCapabilities())
        val context = RemoteBackendContext(deviceId, transport, cache, capabilities)
        val coordinator = RemoteSyncCoordinator(
            deviceId = deviceId,
            transport = transport,
            cache = cache,
            clock = wallClockMs,
            onArtworkFilesRemoved = { names -> deleteArtworkLater(names) },
        )
        val services = if (mode == RemoteSessionMode.PLAY_HERE) {
            val providers = playHereProviders(context) { device.displayName } +
                (PlaybackSource.STREAM_FROM_DEVICE to StreamFromDeviceProvider(context, { device.displayName }, wallClockMs)) +
                savedCopies?.let { copies ->
                    val enabled = { playHereSettings().savedAudio }
                    mapOf(
                        PlaybackSource.SAVED_COPY to SavedCopyProvider(context, copies, enabled),
                        PlaybackSource.SAVE_FROM_DEVICE to SaveFromDeviceProvider(context, copies, { device.displayName }, enabled),
                    )
                }.orEmpty()
            val sources = RemotePlaybackSourceResolver(context, providers,
                priority = { playHereSettings().activeSources }, fallback = { playHereSettings().fallback },
                deviceName = { device.displayName })
            RemoteBackendServices.createPlayHere(context, artworkFiles, local.playback, sources,
                reportPlays = { playHereSettings().reportPlays }, wallClockMs = wallClockMs, scope = work,
                targetLanguage = targetLanguage, savedCopies = savedCopies?.takeIf { playHereSettings().savedAudio },
                deviceName = { device.displayName })
        } else {
            RemoteBackendServices.create(context, artworkFiles, null, monotonicClockMs, targetLanguage, dispatcher)
        }
        val syncEvents = Channel<RemoteEventEnvelope>(SYNC_EVENT_BUFFER)
        val collectors = mutableListOf<Job>()
        var established = false
        var ended = false
        /** The host said it stopped sharing; waiting for it is not a reconnect blip. Cleared on connect. */
        var hostStopped = false
        var resyncPending = false
        var syncJob: Job? = null
        var reconnectJob: Job? = null
    }

    private sealed interface Outcome {
        data object Connected : Outcome

        /** The target was switched away or ended meanwhile; nothing more to do. */
        data object Stopped : Outcome

        data class Retry(val code: RemoteErrorCode) : Outcome

        data class Fatal(val failure: InamiSessionFailure) : Outcome
    }

    /** Still the selected target and not ended by revocation or a fatal failure. */
    private fun isLive(runtime: RemoteRuntime): Boolean = active.value === runtime && !runtime.ended

    private suspend fun launchRemote(
        work: CoroutineScope,
        device: InamiDevice,
        credential: RemoteCredential,
        preferred: RemoteTarget?,
        transport: RemoteTransport,
        afterPublish: () -> Unit,
        mode: RemoteSessionMode = RemoteSessionMode.CONTROL,
    ) {
        currentCoroutineContext().ensureActive()
        val runtime = RemoteRuntime(device, transport, work, mode)
        active.value = runtime
        services.value = runtime.services
        publish(runtime, InamiSession.Connecting(runtime.device.withStatus(InamiDeviceStatus.CONNECTING), mode = runtime.mode))
        afterPublish()
        startCollectors(runtime)
        work.launch { firstConnect(runtime, credential, preferred) }
        if (registry.value.lastDeviceId != device.id) updateRegistry { it.copy(lastDeviceId = device.id) }
    }

    private fun startCollectors(runtime: RemoteRuntime) {
        runtime.collectors += runtime.work.launch {
            runtime.transport.connectionState.collect { state ->
                if (state is RemoteConnectionState.Lost && runtime.established) {
                    runtime.established = false
                    onLoss(runtime, state.code)
                }
            }
        }
        runtime.collectors += runtime.work.launch {
            // Playback and queue events go to the player, which collects them itself.
            runtime.transport.events.collect { event ->
                if (event.type == RemoteEventTypes.AUTH_REVOKED) {
                    onRevoked(runtime)
                } else if (event.type in SYNC_EVENT_TYPES && !runtime.syncEvents.trySend(event).isSuccess) {
                    // A full buffer turns into one complete resync instead of silently lost changes.
                    runtime.resyncPending = true
                }
            }
        }
        runtime.collectors += runtime.work.launch {
            for (event in runtime.syncEvents) {
                if (!runtime.established) continue
                val full = runtime.resyncPending ||
                    event.type == RemoteEventTypes.PERMISSIONS_CHANGED ||
                    event.type == RemoteEventTypes.RESYNC_REQUIRED
                if (full) {
                    runtime.resyncPending = false
                    refresh(runtime)
                } else {
                    onSyncResult(runtime, runtime.coordinator.onEvent(event))
                }
            }
        }
    }

    private suspend fun firstConnect(runtime: RemoteRuntime, credential: RemoteCredential, preferred: RemoteTarget?) {
        when (val outcome = establish(runtime, credential, preferred)) {
            Outcome.Connected, Outcome.Stopped -> Unit
            is Outcome.Retry -> startReconnect(runtime, offline = true)
            is Outcome.Fatal -> fatal(runtime, outcome.failure)
        }
    }

    /**
     * Tries the preferred, discovered and last known endpoints in that order. A host that answers with
     * another device ID is not this device, whatever address or advertisement it has.
     */
    private suspend fun establish(runtime: RemoteRuntime, credential: RemoteCredential, preferred: RemoteTarget?): Outcome {
        val targets = listOfNotNull(
            preferred,
            nearbyDevice(runtime.deviceId)?.target,
            registry.value.device(runtime.deviceId)?.lastTarget,
        ).distinct()
        if (targets.isEmpty()) return Outcome.Fatal(InamiSessionFailure.INVALID_TARGET)
        var lastCode = RemoteErrorCode.HOST_OFFLINE
        var lastVersion: RemoteProtocolCompatibility? = null
        for (target in targets) {
            // Addresses and advertisements are untrusted: the token goes only to a host that proves it
            // holds the pinned key. Only then is an authentication failure a real revocation.
            val pinned = registry.value.hostKeys[runtime.deviceId]
            val identity = runtime.transport.identify(target, runtime.deviceId, pinned)
            if (!isLive(runtime)) return Outcome.Stopped
            if (identity is RemoteResult.Failure) {
                lastCode = if (identity.code == RemoteErrorCode.IDENTITY_MISMATCH) RemoteErrorCode.NOT_FOUND else identity.code
                if (identity.code == RemoteErrorCode.PROTOCOL_UNSUPPORTED) lastVersion = identity.compatibility
                continue
            }
            val verifiedKey = (identity as RemoteResult.Success).value
            val result = runtime.transport.connect(target, credential)
            if (!isLive(runtime)) return Outcome.Stopped
            when (result) {
                is RemoteResult.Success -> {
                    val bootstrap = result.value
                    val compatibility = RemoteProtocol.compatibility(bootstrap.protocolVersion)
                    if (compatibility != RemoteProtocolCompatibility.Compatible) {
                        runtime.transport.disconnect()
                        return Outcome.Fatal(versionFailure(compatibility))
                    }
                    if (bootstrap.deviceId != runtime.deviceId) {
                        runtime.transport.disconnect()
                        lastCode = RemoteErrorCode.NOT_FOUND
                        continue
                    }
                    if (pinned == null) updateRegistry { it.copy(hostKeys = it.hostKeys + (runtime.deviceId to verifiedKey)) }
                    onEstablished(runtime, target, bootstrap)
                    return Outcome.Connected
                }
                is RemoteResult.Failure -> when (result.code) {
                    in CONNECT_AUTH_FAILURES -> return Outcome.Fatal(InamiSessionFailure.AUTH_REVOKED)
                    RemoteErrorCode.PROTOCOL_UNSUPPORTED -> return Outcome.Fatal(versionFailure(result.compatibility))
                    else -> lastCode = result.code
                }
            }
        }
        // Every reachable address answered as a host too old to prove its identity.
        if (lastCode == RemoteErrorCode.PROTOCOL_UNSUPPORTED) return Outcome.Fatal(versionFailure(lastVersion))
        return Outcome.Retry(lastCode)
    }

    private suspend fun onEstablished(runtime: RemoteRuntime, target: RemoteTarget, bootstrap: RemoteBootstrap) {
        runtime.capabilities.value = bootstrap.capabilities
        runtime.established = true
        runtime.hostStopped = false
        runtime.device = runtime.device.copy(
            displayName = displayName(bootstrap.deviceName, runtime.device.displayName),
            platform = bootstrap.platform.name,
            paired = true,
            lastConnectedEpochMs = wallClockMs(),
        ).withEndpoint(target)
        publish(runtime, InamiSession.RemoteConnected(runtime.device.withStatus(InamiDeviceStatus.CONNECTED), mode = runtime.mode))
        runtime.syncJob?.cancel()
        runtime.syncJob = runtime.work.launch { onSyncResult(runtime, runtime.coordinator.synchronize(bootstrap)) }
        updateRegistry {
            it.upsert(runtime.device).copy(
                capabilities = it.capabilities + (runtime.deviceId to bootstrap.capabilities),
                protocolVersions = it.protocolVersions + (runtime.deviceId to bootstrap.protocolVersion),
            )
        }
    }

    private suspend fun onLoss(runtime: RemoteRuntime, code: RemoteErrorCode) {
        when (code) {
            in REVOKED_CODES -> onRevoked(runtime)
            RemoteErrorCode.HOST_STOPPED -> {
                runtime.hostStopped = true
                startReconnect(runtime, offline = true)
            }
            // Events in another version mean the host changed; reconnecting finds out which side must update.
            else -> startReconnect(runtime, offline = false)
        }
    }

    /**
     * Re-reads bootstrap after `permissions.changed`, `sync.required` or a cache clear; narrower access
     * hides first. A response arriving after revocation or a switch is dropped.
     */
    private suspend fun refresh(runtime: RemoteRuntime) {
        runtime.coordinator.invalidateCachedLyrics()
        val fresh = runtime.transport.bootstrap()
        if (!isLive(runtime) || !runtime.established) return
        when (fresh) {
            is RemoteResult.Success -> {
                val bootstrap = fresh.value
                if (bootstrap.deviceId != runtime.deviceId) return
                val narrowed = bootstrap.capabilities.narrows(runtime.capabilities.value)
                runtime.capabilities.value = bootstrap.capabilities
                // The status stays until the next refresh or reconnect, so the user can see why something went away.
                val connected = session.value as? InamiSession.RemoteConnected
                if (connected != null && connected.device.id == runtime.deviceId) {
                    val status = if (narrowed) InamiDeviceStatus.PERMISSION_CHANGED else InamiDeviceStatus.CONNECTED
                    if (narrowed || connected.device.status == InamiDeviceStatus.PERMISSION_CHANGED)
                        publish(runtime, InamiSession.RemoteConnected(runtime.device.withStatus(status), mode = runtime.mode))
                }
                updateRegistry { it.copy(capabilities = it.capabilities + (runtime.deviceId to bootstrap.capabilities)) }
                if (!isLive(runtime)) return
                onSyncResult(runtime, runtime.coordinator.synchronize(bootstrap))
            }
            is RemoteResult.Failure -> if (fresh.code in REVOKED_CODES) onRevoked(runtime)
        }
    }

    private suspend fun onSyncResult(runtime: RemoteRuntime, result: RemoteResult<RemoteSyncSummary>) {
        // Other failures are shown by the sync progress and retried on the next event or reconnect.
        when (result) {
            is RemoteResult.Success -> result.value.actions.forEach { (collection, action) ->
                if (action != RemoteSyncAction.NONE) RemoteLog.sync(runtime.deviceId, collection, action.name.lowercase())
            }
            is RemoteResult.Failure -> RemoteLog.sync(runtime.deviceId, "all", "failed", code = result.code)
        }
        if (result is RemoteResult.Failure && result.code in REVOKED_CODES) {
            onRevoked(runtime)
            return
        }
        if (!isLive(runtime)) return
        val id = runtime.deviceId
        updateRegistry { current ->
            val previous = current.cacheStates[id]
            val state = if (result is RemoteResult.Success) RemoteDeviceCacheState(complete = true, lastSyncedEpochMs = wallClockMs())
                else RemoteDeviceCacheState(complete = false, lastSyncedEpochMs = previous?.lastSyncedEpochMs)
            if (state == previous) current else current.copy(cacheStates = current.cacheStates + (id to state))
        }
    }

    // Reconnect.

    private fun startReconnect(runtime: RemoteRuntime, offline: Boolean) {
        if (!isLive(runtime) || runtime.reconnectJob?.isActive == true) return
        if (!retryEnabled.value) {
            publish(runtime, InamiSession.RemoteOfflineCache(runtime.device.withStatus(InamiDeviceStatus.OFFLINE), runtime.hostStopped, mode = runtime.mode))
            return
        }
        runtime.reconnectJob = runtime.work.launch {
            reconnectLoops.update { it + 1 }
            try {
                reconnect(runtime, offline)
            } finally {
                reconnectLoops.update { it - 1 }
            }
        }
    }

    private suspend fun reconnect(runtime: RemoteRuntime, offline: Boolean) {
        val backoff = newBackoff()
        while (isLive(runtime) && retryEnabled.value) {
            val attempt = backoff.attempt + 1
            val state = if (!offline && attempt <= RECONNECTING_ATTEMPTS) {
                InamiSession.RemoteReconnecting(runtime.device.withStatus(InamiDeviceStatus.RECONNECTING), attempt, mode = runtime.mode)
            } else {
                InamiSession.RemoteOfflineCache(runtime.device.withStatus(InamiDeviceStatus.OFFLINE), runtime.hostStopped, mode = runtime.mode)
            }
            publish(runtime, state)
            delay(backoff.nextDelayMs())
            val credential = credentials.load(runtime.deviceId)
            if (!isLive(runtime)) return
            if (credential == null) {
                onRevoked(runtime)
                return
            }
            when (val outcome = establish(runtime, credential, preferred = null)) {
                Outcome.Connected, Outcome.Stopped -> return
                is Outcome.Fatal -> {
                    fatal(runtime, outcome.failure)
                    return
                }
                is Outcome.Retry -> Unit
            }
        }
    }

    private suspend fun fatal(runtime: RemoteRuntime, failure: InamiSessionFailure) {
        if (failure == InamiSessionFailure.AUTH_REVOKED) onRevoked(runtime) else end(runtime, failure)
    }

    /**
     * The host revoked or no longer accepts this device (FOCUS §66): stop reconnecting, syncing and
     * collecting, close the connection, hide everything shared and delete the useless credential.
     * The cached library stays until the user clears or forgets it; pairing again reuses it.
     */
    private suspend fun onRevoked(runtime: RemoteRuntime): Unit = withContext(NonCancellable) {
        if (runtime.ended) return@withContext
        runtime.capabilities.value = RemoteCapabilities()
        stop(runtime)
        credentials.delete(runtime.deviceId)
        runtime.device = runtime.device.copy(paired = false)
        updateRegistry { current ->
            val known = current.device(runtime.deviceId)
            val updated = if (known == null) current else current.upsert(known.copy(paired = false))
            updated.copy(capabilities = updated.capabilities - runtime.deviceId)
        }
        publish(
            runtime,
            InamiSession.ConnectionFailed(runtime.device.withStatus(InamiDeviceStatus.REVOKED), InamiSessionFailure.AUTH_REVOKED, mode = runtime.mode),
        )
    }

    /** Ends the session without retrying, e.g. when an update is required. Cache and credential stay. */
    private suspend fun end(runtime: RemoteRuntime, failure: InamiSessionFailure): Unit = withContext(NonCancellable) {
        if (runtime.ended) return@withContext
        stop(runtime)
        publish(runtime, InamiSession.ConnectionFailed(runtime.device.withStatus(statusFor(failure)), failure, mode = runtime.mode))
    }

    /** Stops all of [runtime]'s background work and closes its connection; its services stay browsable. */
    private fun stop(runtime: RemoteRuntime) {
        runtime.ended = true
        runtime.established = false
        runtime.reconnectJob?.cancel()
        runtime.syncJob?.cancel()
        runtime.collectors.forEach { it.cancel() }
        runtime.syncEvents.close()
        disconnectLater(runtime.transport)
    }

    private fun publish(runtime: RemoteRuntime, state: InamiSession) {
        if (active.value !== runtime) return
        session.value = state
        logSession(state)
    }

    private fun logSession(state: InamiSession) {
        val remote = state as? InamiSession.Remote ?: return
        val (name, reason) = when (remote) {
            is InamiSession.Connecting -> "connecting" to null
            is InamiSession.Pairing -> "pairing" to null
            is InamiSession.RemoteConnected -> "connected" to remote.device.status.takeIf { it != InamiDeviceStatus.CONNECTED }
            is InamiSession.RemoteReconnecting -> "reconnecting" to null
            is InamiSession.RemoteOfflineCache -> "offline" to null
            is InamiSession.ConnectionFailed -> "failed" to remote.reason
        }
        RemoteLog.connection(remote.device.id, name, remote.device.lastHost, remote.device.lastPort, reason)
    }

    // Pairing.

    /**
     * Shows the target at once as a Remote session with inert services: the cached library of a known
     * device, or nothing for a new address. Commands are refused until the device is connected.
     */
    private fun launchPairing(target: RemoteTarget, hint: InamiDevice?, afterPublish: () -> Unit) {
        val work = newSessionScope()
        val transport = transportFactory()
        pairingTransport = transport
        val device = (hint ?: InamiDevice(PROVISIONAL_PREFIX + target.authority, target.host, UNKNOWN_PLATFORM))
            .withEndpoint(target)
            .withStatus(InamiDeviceStatus.AVAILABLE)
        val capabilities = MutableStateFlow(registry.value.capabilities[device.id] ?: RemoteCapabilities())
        val inert = RemoteBackendServices.create(
            RemoteBackendContext(device.id, transport, cache, capabilities),
            artworkFiles,
            null,
            monotonicClockMs,
            targetLanguage,
            dispatcher,
        )
        pairingServices = inert
        services.value = inert
        session.value = InamiSession.Connecting(device.withStatus(InamiDeviceStatus.CONNECTING))
        afterPublish()
        work.launch { pair(work, transport, target, device) }
    }

    private suspend fun pair(work: CoroutineScope, transport: RemoteTransport, target: RemoteTarget, device: InamiDevice) {
        val secret = newClientSecret()
        val challenge = when (val started = transport.startPairing(target, RemotePairingRequest(client, requestedAccess = RemoteAccessLevel.FULL_CONTROL, clientSecret = secret))) {
            is RemoteResult.Success -> started.value
            is RemoteResult.Failure -> return pairingFailed(work, device, startFailure(started))
        }
        work.ensureActive()
        session.value = InamiSession.Pairing(device.withStatus(InamiDeviceStatus.PAIRING), challenge.code)
        val maxPolls = maxOf(1L, pairingTimeoutMs / pairingPollIntervalMs)
        var polls = 0L
        while (polls++ < maxPolls) {
            delay(pairingPollIntervalMs)
            when (val polled = transport.pollPairing(target, challenge.requestId, secret)) {
                is RemoteResult.Success -> when (polled.value.status) {
                    RemotePairingStatus.PENDING -> Unit
                    RemotePairingStatus.APPROVED -> return approved(work, transport, target, device, polled.value)
                    RemotePairingStatus.DENIED -> return pairingFailed(work, device, InamiSessionFailure.PAIRING_DENIED)
                    RemotePairingStatus.EXPIRED -> return pairingFailed(work, device, InamiSessionFailure.PAIRING_EXPIRED)
                }
                is RemoteResult.Failure -> {
                    val failure = pollFailure(polled)
                    if (failure != null) return pairingFailed(work, device, failure)
                }
            }
        }
        pairingFailed(work, device, InamiSessionFailure.PAIRING_EXPIRED)
    }

    /**
     * Saves the credential under the ID the host reported, then connects with the pairing transport.
     * When the target was chosen as a known or discovered device, the host must report that same ID;
     * otherwise the token is discarded unsaved. Only a manual address may learn its ID here.
     */
    private suspend fun approved(
        work: CoroutineScope,
        transport: RemoteTransport,
        target: RemoteTarget,
        expected: InamiDevice,
        result: RemotePairingResult,
    ) {
        val info = result.device
        val token = result.token
        if (info == null || token == null || token.isBlank() || !isValidDeviceId(info.id)) {
            return pairingFailed(work, expected, InamiSessionFailure.UNKNOWN)
        }
        val expectedId = expected.id.takeUnless { it.startsWith(PROVISIONAL_PREFIX) }
        if (expectedId != null && expectedId != info.id) {
            return pairingFailed(work, expected, InamiSessionFailure.INVALID_TARGET)
        }
        // Hosts before identity keys (protocol 2) cannot prove who they are.
        val identityKey = info.identityKey ?: return pairingFailed(work, expected, InamiSessionFailure.HOST_UPDATE_REQUIRED)
        // The pairing host must hold the key it hands over before the token is kept.
        if (transport.identify(target, info.id, identityKey) !is RemoteResult.Success) {
            return pairingFailed(work, expected, InamiSessionFailure.INVALID_TARGET)
        }
        work.ensureActive()
        val credential = RemoteCredential(info.id, token)
        credentials.save(credential)
        work.ensureActive()
        val previous = registry.value.device(info.id)
        val device = (previous ?: InamiDevice(info.id, info.id, info.platform.name)).copy(
            displayName = displayName(info.name, previous?.displayName ?: info.id),
            platform = info.platform.name,
            paired = true,
            status = InamiDeviceStatus.AVAILABLE,
            knownPlaying = false,
        ).withEndpoint(target)
        updateRegistry { it.upsert(device).copy(hostKeys = it.hostKeys + (info.id to identityKey)) }
        val inert = pairingServices
        pairingServices = null
        pairingTransport = null
        launchRemote(work, device, credential, target, transport, afterPublish = { inert?.release() }, mode = requestedMode)
    }

    private fun pairingFailed(work: CoroutineScope, device: InamiDevice, failure: InamiSessionFailure) {
        work.ensureActive()
        session.value = InamiSession.ConnectionFailed(device.withStatus(statusFor(failure)), failure)
    }

    // Registry and devices.

    /** Applies [transform] and persists the newest registry; concurrent saves never leave an older one on disk. */
    private suspend fun updateRegistry(transform: (RemoteDeviceRegistry) -> RemoteDeviceRegistry) {
        registry.value = transform(registry.value)
        if (!persistRegistry) return
        saveLock.withLock {
            try {
                deviceStore.save(registry.value)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Not persisting only costs the device list at next start; the session keeps working.
            }
        }
    }

    private fun nearbyDevice(deviceId: String): DiscoveredRemoteDevice? = nearby.value.firstOrNull { it.id == deviceId }

    private fun activePlaying(): Flow<Boolean> = services.flatMapLatest { current ->
        if (current is RemoteBackendServices) current.playback.state.map { it.isPlaying }.distinctUntilChanged() else flowOf(false)
    }

    private fun merge(
        known: RemoteDeviceRegistry,
        found: List<DiscoveredRemoteDevice>,
        current: InamiSession,
        playing: Boolean,
        others: Map<String, Boolean>,
    ): List<InamiDevice> {
        val activeDevice = (current as? InamiSession.Remote)?.device
        val foundById = found.filter { it.id != local.key.installationId }.associateBy { it.id }
        val devices = known.devices.map { device ->
            val announced = foundById[device.id]
            val status = when {
                activeDevice != null && activeDevice.id == device.id -> activeDevice.status
                !device.paired -> InamiDeviceStatus.REVOKED
                announced != null -> announcedStatus(announced)
                discovery == null -> InamiDeviceStatus.AVAILABLE
                else -> InamiDeviceStatus.OFFLINE
            }
            val knownPlaying = if (activeDevice?.id == device.id) playing else others[device.id] == true
            device.copy(status = status, knownPlaying = knownPlaying)
        }
        val knownIds = known.devices.mapTo(HashSet()) { it.id }
        val discovered = foundById.values.filter { it.id !in knownIds }.map { announced ->
            InamiDevice(
                id = announced.id,
                displayName = displayName(announced.displayName, announced.id),
                platform = announced.platform,
                lastHost = announced.target.host,
                lastPort = announced.target.port,
                status = activeDevice?.takeIf { it.id == announced.id }?.status ?: announcedStatus(announced),
            )
        }
        return devices + discovered
    }

    // Artwork files and failures.

    private fun deleteArtworkLater(names: List<String>) {
        if (names.isNotEmpty()) scope.launch { deleteArtwork(names) }
    }

    private suspend fun deleteArtwork(names: List<String>) {
        for (name in names) {
            if (!RemoteArtworkRepository.isCacheFileName(name)) continue
            try {
                artworkFiles.delete(name)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // A leftover image file is harmless: its cache row is gone and nothing refers to it.
            }
        }
    }

    private fun onUnexpectedFailure(failedGeneration: Long) {
        if (failedGeneration != generation) return
        val current = session.value
        if (current is InamiSession.Remote && current !is InamiSession.ConnectionFailed) {
            // Keeps the mode, so Play here doesn't read as a failed Control session.
            val failed = InamiSession.ConnectionFailed(current.device, InamiSessionFailure.UNKNOWN, mode = current.mode)
            session.value = failed
            logSession(failed)
        }
    }

    /** Tags every coroutine of one target so late failures can be attributed to it. */
    private class SessionMarker(val generation: Long) : AbstractCoroutineContextElement(SessionMarker) {
        companion object Key : CoroutineContext.Key<SessionMarker>
    }

    companion object {
        private const val PEEK_TIMEOUT_MS = 3_000L
        const val DEFAULT_PAIRING_POLL_INTERVAL_MS = 1_500L
        const val DEFAULT_PAIRING_TIMEOUT_MS = 5 * 60_000L

        /** ID prefix of the placeholder device shown while a manual address pairs; never stored. */
        const val PROVISIONAL_PREFIX = "pending:"

        /** Reconnect attempts shown as Reconnecting before the session is labelled Offline. */
        const val RECONNECTING_ATTEMPTS = 3

        private const val UNKNOWN_PLATFORM = "UNKNOWN"
        private const val MAX_NAME_LENGTH = 80
        private const val MAX_DEVICE_ID_LENGTH = 128
        private const val SYNC_EVENT_BUFFER = 64
        private const val DISCONNECT_TIMEOUT_MS = 2_000L

        /** A rejected credential at connect time: the host no longer knows or accepts this device. */
        private val CONNECT_AUTH_FAILURES = setOf(
            RemoteErrorCode.AUTH_REQUIRED,
            RemoteErrorCode.AUTH_DENIED,
            RemoteErrorCode.AUTH_REVOKED,
        )

        /** Revocation on an established connection. AUTH_REQUIRED there only means "not connected". */
        private val REVOKED_CODES = setOf(RemoteErrorCode.AUTH_DENIED, RemoteErrorCode.AUTH_REVOKED)

        private val SYNC_EVENT_TYPES = setOf(
            RemoteEventTypes.LIBRARY_REVISION,
            RemoteEventTypes.SONG_CHANGED,
            RemoteEventTypes.SONG_DELETED,
            RemoteEventTypes.ALBUM_CHANGED,
            RemoteEventTypes.ARTIST_CHANGED,
            RemoteEventTypes.GENRE_CHANGED,
            RemoteEventTypes.PLAYLIST_CHANGED,
            RemoteEventTypes.PLAYLIST_DELETED,
            RemoteEventTypes.FAVOURITES_CHANGED,
            RemoteEventTypes.HISTORY_CHANGED,
            RemoteEventTypes.STATS_CHANGED,
            RemoteEventTypes.LYRICS_CHANGED,
            RemoteEventTypes.ARTWORK_CHANGED,
            RemoteEventTypes.PERMISSIONS_CHANGED,
            RemoteEventTypes.RESYNC_REQUIRED,
        )

        private fun InamiSession.Remote.isInProgress(): Boolean = when (this) {
            is InamiSession.Connecting, is InamiSession.Pairing, is InamiSession.RemoteConnected, is InamiSession.RemoteReconnecting -> true
            is InamiSession.RemoteOfflineCache, is InamiSession.ConnectionFailed -> false
        }

        private fun InamiDevice.withStatus(status: InamiDeviceStatus): InamiDevice = copy(status = status)

        private fun announcedStatus(announced: DiscoveredRemoteDevice): InamiDeviceStatus {
            val version = announced.protocolVersion ?: return InamiDeviceStatus.AVAILABLE
            return when (RemoteProtocol.compatibility(version)) {
                RemoteProtocolCompatibility.Compatible -> InamiDeviceStatus.AVAILABLE
                RemoteProtocolCompatibility.ClientTooOld -> InamiDeviceStatus.UPDATE_REQUIRED
                RemoteProtocolCompatibility.HostTooOld -> InamiDeviceStatus.HOST_UPDATE_REQUIRED
            }
        }

        private fun displayName(name: String, fallback: String): String = name.trim().take(MAX_NAME_LENGTH).ifBlank { fallback }

        private fun isValidDeviceId(id: String): Boolean =
            id.isNotEmpty() && id.length <= MAX_DEVICE_ID_LENGTH && id.none(Char::isWhitespace) && !id.startsWith(PROVISIONAL_PREFIX)

        private fun statusFor(failure: InamiSessionFailure): InamiDeviceStatus = when (failure) {
            InamiSessionFailure.UPDATE_REQUIRED -> InamiDeviceStatus.UPDATE_REQUIRED
            InamiSessionFailure.HOST_UPDATE_REQUIRED -> InamiDeviceStatus.HOST_UPDATE_REQUIRED
            InamiSessionFailure.PROTOCOL_INCOMPATIBLE -> InamiDeviceStatus.PROTOCOL_INCOMPATIBLE
            InamiSessionFailure.AUTH_REVOKED -> InamiDeviceStatus.REVOKED
            InamiSessionFailure.HOST_OFFLINE, InamiSessionFailure.INVALID_TARGET -> InamiDeviceStatus.OFFLINE
            else -> InamiDeviceStatus.AVAILABLE
        }

        /** Which device must update; unknown means the other device answered in no known Inami shape. */
        private fun versionFailure(compatibility: RemoteProtocolCompatibility?): InamiSessionFailure = when (compatibility) {
            RemoteProtocolCompatibility.ClientTooOld -> InamiSessionFailure.UPDATE_REQUIRED
            RemoteProtocolCompatibility.HostTooOld -> InamiSessionFailure.HOST_UPDATE_REQUIRED
            RemoteProtocolCompatibility.Compatible, null -> InamiSessionFailure.PROTOCOL_INCOMPATIBLE
        }

        private fun startFailure(failure: RemoteResult.Failure): InamiSessionFailure = when (failure.code) {
            RemoteErrorCode.HOST_OFFLINE -> InamiSessionFailure.HOST_OFFLINE
            RemoteErrorCode.SERVER_BUSY -> InamiSessionFailure.SERVER_BUSY
            RemoteErrorCode.PROTOCOL_UNSUPPORTED -> versionFailure(failure.compatibility)
            RemoteErrorCode.AUTH_DENIED, RemoteErrorCode.AUTH_REVOKED, RemoteErrorCode.PERMISSION_DENIED -> InamiSessionFailure.PAIRING_DENIED
            else -> InamiSessionFailure.UNKNOWN
        }

        /** Null keeps polling: an offline or busy host may still answer before the request expires. */
        private fun pollFailure(failure: RemoteResult.Failure): InamiSessionFailure? = when (failure.code) {
            RemoteErrorCode.NOT_FOUND -> InamiSessionFailure.PAIRING_EXPIRED
            RemoteErrorCode.AUTH_DENIED, RemoteErrorCode.AUTH_REVOKED, RemoteErrorCode.PERMISSION_DENIED -> InamiSessionFailure.PAIRING_DENIED
            RemoteErrorCode.PROTOCOL_UNSUPPORTED -> versionFailure(failure.compatibility)
            RemoteErrorCode.HOST_OFFLINE, RemoteErrorCode.SERVER_BUSY, RemoteErrorCode.INTERNAL_ERROR -> null
            else -> InamiSessionFailure.UNKNOWN
        }
    }
}

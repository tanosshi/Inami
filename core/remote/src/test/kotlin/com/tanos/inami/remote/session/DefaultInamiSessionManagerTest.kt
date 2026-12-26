package com.tanos.inami.remote.session

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.HomeStatsRepository
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.model.Lyrics
import com.tanos.inami.remote.backend.RemoteArtworkFileStore
import com.tanos.inami.remote.backend.player.RemotePlayerController
import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.backend.playhere.RemoteSavedCopies
import com.tanos.inami.remote.backend.playhere.SavedCopy
import com.tanos.inami.remote.cache.RemotePlayReportEntity
import com.tanos.inami.remote.cache.RoomRemoteCacheStore
import com.tanos.inami.remote.cache.createTestRemoteCacheDatabase
import com.tanos.inami.remote.host.RemoteArtworkSize
import com.tanos.inami.remote.protocol.RemoteArtworkRef
import com.tanos.inami.remote.protocol.INAMI_REMOTE_PROTOCOL_VERSION
import com.tanos.inami.remote.protocol.RemoteEventEnvelope
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemoteEventTypes
import com.tanos.inami.remote.protocol.RemoteBootstrap
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteClientInfo
import com.tanos.inami.remote.protocol.RemotePlatform
import com.tanos.inami.remote.transport.FakeRemoteHost
import com.tanos.inami.remote.transport.FakeRemoteTransport
import com.tanos.inami.remote.transport.InMemoryRemoteCredentialStore
import com.tanos.inami.remote.transport.RemoteConnectionState
import com.tanos.inami.remote.transport.RemoteCredential
import com.tanos.inami.remote.transport.RemoteCredentialStore
import com.tanos.inami.remote.transport.RemoteFixtureLibrary
import com.tanos.inami.remote.transport.RemotePlayItemRequest
import com.tanos.inami.remote.backend.RemoteUris
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.SongSource
import com.tanos.inami.remote.transport.RemoteFixtureLibrary.Companion.songId
import com.tanos.inami.remote.transport.RemoteResult
import com.tanos.inami.remote.transport.RemoteTransport
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class DefaultInamiSessionManagerTest {
    private val directory = Files.createTempDirectory("inami-remote-session-")
    private val database = createTestRemoteCacheDatabase(directory)
    private val cache = RoomRemoteCacheStore(database.remoteDao())
    private val host = FakeRemoteHost(RemoteFixtureLibrary.generate(seed = 5, songCount = 300))
    private val deviceId = host.device.id

    /** Manager, players and host share one thread, like the single-threaded fake host expects. */
    private val executor = Executors.newSingleThreadExecutor()
    private val dispatcher = executor.asCoroutineDispatcher()
    private val observers = CoroutineScope(SupervisorJob() + dispatcher)

    private val transports = Collections.synchronizedList(mutableListOf<FakeRemoteTransport>())
    private val credentials = InMemoryRemoteCredentialStore()
    private val devices = MemoryDeviceStore()
    private val artwork = MemoryArtworkStore()
    private val savedCopies = RecordingSavedCopies()
    private val backoffs = AtomicInteger()
    private val managers = mutableListOf<DefaultInamiSessionManager>()

    /** Every call any local service receives; switching targets must not touch them at all. */
    private val localCalls: MutableList<String> = java.util.concurrent.CopyOnWriteArrayList()
    private val localPlayerState = kotlinx.coroutines.flow.MutableStateFlow(com.tanos.inami.model.PlaybackState())
    private val localPositionState = kotlinx.coroutines.flow.MutableStateFlow(com.tanos.inami.model.PlaybackPositionState())
    /** Arguments of the local player's `setQueueAt`: items, start index and position. */
    private val handedOver = Collections.synchronizedList(mutableListOf<Any?>())
    private val local = LocalBackendServices(
        key = BackendKey.Local("this-pc"),
        playback = recording<PlayerController>("player"),
        music = recording<MusicRepository>("music"),
        playlists = recording<PlaylistRepository>("playlists"),
        favorites = recording<FavoritesRepository>("favorites"),
        lyrics = recording<LyricsRepository>("lyrics"),
        homeStats = recording<HomeStatsRepository>("homeStats"),
    )

    @After
    fun cleanup() {
        managers.forEach(DefaultInamiSessionManager::close)
        observers.cancel()
        runBlocking { delay(50) }
        database.close()
        executor.shutdownNow()
        directory.toFile().deleteRecursively()
    }

    private fun newTransport(): RemoteTransport = FakeRemoteTransport(host).also { transports += it }

    private fun manager(
        discovery: RemoteDiscovery? = null,
        deviceStore: RemoteDeviceStore = devices,
        transportFactory: () -> RemoteTransport = { newTransport() },
        credentialStore: RemoteCredentialStore = credentials,
    ) = DefaultInamiSessionManager(
        local = local,
        client = RemoteClientInfo(id = "this-pc", name = "Desk", platform = RemotePlatform.WINDOWS),
        cache = cache,
        credentials = credentialStore,
        deviceStore = deviceStore,
        artworkFiles = artwork,
        transportFactory = transportFactory,
        newClientSecret = { "c".repeat(43) },
        wallClockMs = { 1_000L },
        monotonicClockMs = { 0L },
        discovery = discovery,
        dispatcher = dispatcher,
        newBackoff = {
            backoffs.incrementAndGet()
            ReconnectBackoff(initialDelayMs = 20, maxDelayMs = 40, jitterRatio = 0.0)
        },
        pairingPollIntervalMs = 10,
        pairingTimeoutMs = 5_000,
        savedCopies = savedCopies,
    ).also { managers += it }

    private suspend fun <T> onHost(block: () -> T): T = withContext(dispatcher) { block() }

    private suspend inline fun <reified S : InamiSession> DefaultInamiSessionManager.awaitSession(): S =
        withTimeout(10_000) { activeSession.first { it is S } as S }

    private suspend fun <T> StateFlow<T>.await(predicate: (T) -> Boolean): T = withTimeout(10_000) { first(predicate) }

    private suspend fun awaitSynced() = withTimeout(20_000) {
        while (cache.dao.songCount(deviceId) < host.songCount()) delay(10)
    }

    /** Pairs [target] through the host's approval and waits for the connected, synced session. */
    private suspend fun DefaultInamiSessionManager.pairAndConnect(target: RemoteTarget = TARGET_A, sync: Boolean = true): InamiDevice {
        connect(target)
        val pairing = awaitSession<InamiSession.Pairing>()
        assertEquals(6, pairing.verificationCode?.length)
        // A pairing Remote session never exposes the local player.
        assertTrue(activeServices.value is RemoteBackendServices)
        onHost { host.approvePairing(host.pendingPairingIds().single()) }
        val connected = awaitSession<InamiSession.RemoteConnected>()
        if (sync) awaitSynced()
        return connected.device
    }

    private fun assertNoPause() {
        assertTrue(localCalls.toString(), localCalls.isEmpty())
        transports.toList().forEach { assertFalse(it.calls.toString(), "pause" in it.calls) }
        assertFalse("pause" in host.requestLog)
    }

    @Test
    fun versionFailuresSayWhichDeviceMustUpdate() = runBlocking<Unit> {
        val manager = manager()
        manager.pairAndConnect(sync = false)
        suspend fun failureAfter(change: () -> Unit): InamiSessionFailure {
            manager.useLocalDevice()
            manager.awaitSession<InamiSession.Local>()
            onHost(change)
            manager.connect(deviceId)
            return manager.awaitSession<InamiSession.ConnectionFailed>().reason
        }
        assertEquals(InamiSessionFailure.UPDATE_REQUIRED,
            failureAfter { host.protocolVersion = INAMI_REMOTE_PROTOCOL_VERSION + 1 })
        assertEquals(InamiSessionFailure.HOST_UPDATE_REQUIRED,
            failureAfter { host.protocolVersion = INAMI_REMOTE_PROTOCOL_VERSION - 1 })
        assertEquals(InamiSessionFailure.HOST_UPDATE_REQUIRED, failureAfter {
            host.protocolVersion = INAMI_REMOTE_PROTOCOL_VERSION
            host.identityRoute = false
        })
    }

    @Test
    fun continueHereTakesOverTheQueueAtTheSamePositionAndPausesTheOtherDevice() = runBlocking<Unit> {
        val ids = listOf(songId(1), songId(2), songId(3))
        onHost {
            host.playItem(RemotePlayItemRequest(songIds = ids, startIndex = 1))
            host.seek(42_000)
        }
        val manager = manager()
        manager.pairAndConnect(sync = false)
        val control = manager.activeServices.value as RemoteBackendServices
        control.playback.state.await { it.queue.size == 3 && it.currentIndex == 1 }

        val failure = RemoteHandover(manager).continueHere()
        assertNull("$failure; session=${manager.activeSession.value}; services=${manager.activeServices.value.key}; " +
            "calls=${transports.map { it.calls.takeLast(12) }}; host=${host.requestLog.takeLast(12)}", failure)
        val here = manager.activeServices.value as RemoteBackendServices
        assertEquals(RemoteSessionMode.PLAY_HERE, here.mode)
        @Suppress("UNCHECKED_CAST")
        val items = handedOver[0] as List<MediaItemSpec>
        assertEquals(ids, items.map { RemoteUris.parseSong(it.uri)?.second })
        assertTrue(items.all { it.source == SongSource.REMOTE })
        assertEquals(1, handedOver[1])
        assertEquals(42_000L, handedOver[2])
        withTimeout(5_000) { while ("pause" !in host.requestLog) delay(10) }
    }

    @Test
    fun playHereUsesThisDevicesPlayerAndSwitchingModesNeverTouchesEitherPlayer() = runBlocking<Unit> {
        val manager = manager()
        manager.pairAndConnect(sync = false)
        manager.connect(deviceId, RemoteSessionMode.PLAY_HERE)
        val playing = manager.activeSession.await { (it as? InamiSession.RemoteConnected)?.mode == RemoteSessionMode.PLAY_HERE }
            as InamiSession.RemoteConnected
        val services = manager.activeServices.value as RemoteBackendServices
        assertEquals(BackendKey.Remote(deviceId, RemoteSessionMode.PLAY_HERE), services.key)
        assertEquals(services.key, playing.backendKey)
        assertNull(services.remotePlayer)
        assertTrue(services.capabilities.value.playback)
        // Play here only reads the local player's state; the one command is installing its resolver.
        fun commands() = localCalls.filterNot { it.startsWith("player.get") }
        assertEquals(listOf("player.setRemoteSourceResolver"), commands())

        // Offline, this device can still play what it has; Control needs the connection.
        assertTrue(InamiSession.RemoteOfflineCache(playing.device, mode = RemoteSessionMode.PLAY_HERE).allowsCommands)
        assertFalse(InamiSession.RemoteOfflineCache(playing.device).allowsCommands)

        manager.connect(deviceId)
        manager.activeSession.await { (it as? InamiSession.RemoteConnected)?.mode == RemoteSessionMode.CONTROL }
        assertNotNull((manager.activeServices.value as RemoteBackendServices).remotePlayer)
        assertEquals(listOf("player.setRemoteSourceResolver", "player.setRemoteSourceResolver"), commands())
        assertFalse(host.requestLog.any { it in setOf("play", "pause") })
    }

    @Test
    fun aHostThatStopsSharingIsShownAsTurnedOffUntilItReturns() = runBlocking<Unit> {
        val manager = manager()
        manager.pairAndConnect(sync = false)
        onHost {
            transports.last().hostLost(RemoteErrorCode.HOST_STOPPED)
            host.online = false
        }
        val stopped = manager.awaitSession<InamiSession.RemoteOfflineCache>()
        assertTrue(stopped.hostStopped)
        onHost { host.online = true }
        manager.awaitSession<InamiSession.RemoteConnected>()
        // An ordinary network drop afterwards is a reconnect again, not a stopped host.
        onHost { host.online = false }
        manager.awaitSession<InamiSession.RemoteReconnecting>()
        assertFalse(manager.awaitSession<InamiSession.RemoteOfflineCache>().hostStopped)
    }

    @Test
    fun narrowedAccessIsShownUntilTheHostRestoresIt() = runBlocking<Unit> {
        val manager = manager()
        manager.pairAndConnect(sync = false)
        fun status(session: InamiSession) = (session as? InamiSession.RemoteConnected)?.device?.status
        onHost {
            host.capabilities = host.capabilities.copy(playlistEditing = false)
            transports.last().hostEvent(RemoteEventEnvelope(RemoteEventTypes.PERMISSIONS_CHANGED))
        }
        manager.activeSession.await { status(it) == InamiDeviceStatus.PERMISSION_CHANGED }
        onHost {
            host.capabilities = FakeRemoteHost.DEFAULT_CAPABILITIES
            transports.last().hostEvent(RemoteEventEnvelope(RemoteEventTypes.PERMISSIONS_CHANGED))
        }
        manager.activeSession.await { status(it) == InamiDeviceStatus.CONNECTED }
    }

    @Test
    fun localRemoteLocalSwapsServicesCancelsRemoteWorkAndNeverPauses() = runBlocking<Unit> {
        val manager = manager()
        assertSame(local, manager.activeServices.value)
        assertEquals(InamiSession.Local(local.key), manager.activeSession.value)

        val device = manager.pairAndConnect()
        assertEquals(deviceId, device.id)
        assertEquals(TARGET_A, device.lastTarget)
        val remote = manager.activeServices.value as RemoteBackendServices
        assertEquals(BackendKey.Remote(deviceId), remote.key)
        assertEquals(1, credentials.size)
        assertEquals(deviceId, devices.stored.lastDeviceId)
        manager.knownDevices.await { list -> list.singleOrNull()?.status == InamiDeviceStatus.CONNECTED }

        remote.playback.play()
        remote.playback.state.await { it.isPlaying }

        manager.useLocalDevice()
        assertSame(local, manager.activeServices.value)
        assertEquals(InamiSession.Local(local.key), manager.activeSession.value)
        assertNull(devices.stored.lastDeviceId)
        val transport = transports.single()
        transport.connectionState.await { it is RemoteConnectionState.Disconnected }

        // Remote work is gone: host changes reach nobody and trigger no requests.
        val requests = onHost { host.requestLog.size }
        onHost { host.deleteSong(songId(3)) }
        delay(200)
        assertEquals(requests, onHost { host.requestLog.size })
        assertEquals(0, manager.activeReconnectLoops.value)
        assertNoPause()
    }

    @Test
    fun closingWaitsUntilNoRemoteWorkCanTouchTheCache() = runBlocking<Unit> {
        val manager = manager()
        manager.pairAndConnect()
        manager.close()
        withTimeout(5_000) { manager.awaitClosed() }
        val requests = onHost { host.requestLog.size }
        // Nothing still running may reach the host (or the cache) once close has been awaited.
        onHost { host.deleteSong(songId(3)) }
        delay(200)
        assertEquals(requests, onHost { host.requestLog.size })
    }

    @Test
    fun connectingToADeviceWithNoRouteReportsWhyInsteadOfWaiting() = runBlocking<Unit> {
        val manager = manager()
        val message = com.tanos.inami.remote.ui.runSessionAction(com.tanos.inami.remote.ui.RemoteSessionAction.CONNECT) {
            manager.connect("never-seen")
        }
        assertEquals(com.tanos.inami.remote.ui.RemoteErrorMessages.forFailure(InamiSessionFailure.HOST_OFFLINE, "never-seen"), message)
        assertSame(local, manager.activeServices.value)
        assertEquals(InamiSession.Local(local.key), manager.activeSession.value)
    }

    @Test
    fun anotherDeviceAtTheSameAddressNeverReceivesTheTokenOrRevokesThePairing() = runBlocking<Unit> {
        val manager = manager()
        manager.pairAndConnect()
        assertEquals(onHost { host.hostKey.publicKey }, devices.stored.hostKeys[deviceId])
        val credential = checkNotNull(credentials.load(deviceId))

        // The phone leaves; a different device answers at its address with the same advertised ID and
        // would reject the token. Before identity pinning this deleted the pairing.
        onHost { host.online = false }
        manager.awaitSession<InamiSession.RemoteReconnecting>()
        val bootstrapsBefore = onHost {
            host.hostKey = com.tanos.inami.remote.auth.RemoteHostKey.generate()
            host.revoke(credential)
            host.online = true
            host.requestLog.count { it == "bootstrap" }
        }
        withTimeout(10_000) { while (onHost { host.requestLog.count { it == "identify" } } < 3) delay(10) }
        delay(100)
        assertEquals("The token must never reach an unverified host", bootstrapsBefore, onHost { host.requestLog.count { it == "bootstrap" } })
        assertEquals(1, credentials.size)
        val session = manager.activeSession.value
        assertTrue(session.toString(), session is InamiSession.RemoteReconnecting || session is InamiSession.RemoteOfflineCache)
        assertNoPause()
    }

    @Test
    fun turningOffRetriesDoesNotCancelAnExplicitConnectionInProgress() = runBlocking<Unit> {
        val previous = manager()
        previous.pairAndConnect()
        previous.close()
        val gate = CompletableDeferred<Unit>()
        val current = manager(transportFactory = {
            GatedTransport(FakeRemoteTransport(host).also { transports += it }, gate)
        })
        current.connect(deviceId)
        current.awaitSession<InamiSession.Connecting>()
        current.setReconnectAutomatically(false)
        delay(100)
        assertTrue(current.activeSession.value is InamiSession.Connecting)
        gate.complete(Unit)
        current.awaitSession<InamiSession.RemoteConnected>()
        assertFalse(current.reconnectAutomatically.value)
        assertNoPause()
    }

    @Test
    fun disablingAutomaticReconnectStopsRetriesAndEnablingResumesWithoutPairing() = runBlocking<Unit> {
        val manager = manager()
        manager.pairAndConnect()
        assertTrue(manager.reconnectAutomatically.value)
        onHost { host.online = false }
        manager.awaitSession<InamiSession.RemoteReconnecting>()
        manager.setReconnectAutomatically(false)
        manager.activeReconnectLoops.await { it == 0 }
        manager.awaitSession<InamiSession.RemoteOfflineCache>()
        val attempts = onHost { transports.single().calls.count { it == "connect" } }
        delay(160)
        assertEquals(attempts, onHost { transports.single().calls.count { it == "connect" } })
        assertEquals(host.songCount(), cache.dao.songCount(deviceId))
        onHost { host.online = true }
        delay(100)
        assertTrue(manager.activeSession.value is InamiSession.RemoteOfflineCache)
        manager.setReconnectAutomatically(true)
        manager.awaitSession<InamiSession.RemoteConnected>()
        assertEquals(1, credentials.size)
        assertNoPause()
    }

    @Test
    fun disabledAutomaticReconnectKeepsExplicitConnectionsAndNeverRetriesRevocation() = runBlocking<Unit> {
        val manager = manager()
        manager.setReconnectAutomatically(false)
        manager.pairAndConnect()
        val credential = checkNotNull(credentials.load(deviceId))
        onHost { host.revoke(credential) }
        manager.awaitSession<InamiSession.ConnectionFailed>()
        manager.setReconnectAutomatically(true)
        delay(160)
        assertEquals(0, manager.activeReconnectLoops.value)
        assertTrue(manager.activeSession.value is InamiSession.ConnectionFailed)
        assertEquals(0, credentials.size)
        assertNoPause()
    }

    @Test
    fun cancellingCallerDuringSwitchStillReleasesOldRuntimeAndPublishesMatchingServices() = runBlocking<Unit> {
        val cancelling = CompletableDeferred<Unit>()
        val finishCleanup = CompletableDeferred<Unit>()
        var gateCleanup = false
        var first = true
        val manager = manager(transportFactory = {
            val delegate = newTransport()
            if (!first) delegate else {
                first = false
                object : RemoteTransport by delegate {
                    override val events = kotlinx.coroutines.flow.flow {
                        try { delegate.events.collect { emit(it) } }
                        finally {
                            if (gateCleanup) withContext(kotlinx.coroutines.NonCancellable) {
                                cancelling.complete(Unit)
                                finishCleanup.await()
                            }
                        }
                    }
                }
            }
        })
        manager.pairAndConnect()
        gateCleanup = true
        val caller = launch { manager.connect(TARGET_B) }
        withTimeout(10000) { cancelling.await() }
        caller.cancel()
        finishCleanup.complete(Unit)
        caller.join()
        val pairing = manager.awaitSession<InamiSession.Pairing>()
        assertEquals(TARGET_B, pairing.device.lastTarget)
        assertEquals(BackendKey.Remote(pairing.device.id), manager.activeServices.value.key)
        transports.first().connectionState.await { it is RemoteConnectionState.Disconnected }
        assertNoPause()
    }

    @Test
    fun onlyOneReconnectLoopRunsAndSwitchingCancelsIt() = runBlocking<Unit> {
        val manager = manager()
        manager.pairAndConnect()
        val mostLoops = AtomicInteger()
        observers.launch { manager.activeReconnectLoops.collect { loops -> mostLoops.accumulateAndGet(loops) { a, b -> maxOf(a, b) } } }

        onHost { host.online = false }
        manager.awaitSession<InamiSession.RemoteReconnecting>()
        manager.awaitSession<InamiSession.RemoteOfflineCache>()
        assertEquals(1, manager.activeReconnectLoops.value)
        assertEquals(1, backoffs.get())
        // The cached library stays browsable offline.
        assertEquals(host.songCount(), cache.dao.songCount(deviceId))

        // Choosing the offline device again restarts its session: the old loop ends, one new loop runs.
        manager.connect(deviceId)
        manager.awaitSession<InamiSession.RemoteOfflineCache>()
        assertEquals(2, backoffs.get())
        assertEquals(1, manager.activeReconnectLoops.value)

        onHost { host.online = true }
        manager.awaitSession<InamiSession.RemoteConnected>()
        manager.activeReconnectLoops.await { it == 0 }

        onHost { host.online = false }
        manager.awaitSession<InamiSession.RemoteReconnecting>()
        manager.useLocalDevice()
        manager.activeReconnectLoops.await { it == 0 }
        delay(150)
        assertEquals(InamiSession.Local(local.key), manager.activeSession.value)
        assertEquals(1, mostLoops.get())
        assertNoPause()
    }

    @Test
    fun revocationStopsReconnectingAndKeepsTheCache() = runBlocking<Unit> {
        val manager = manager()
        manager.pairAndConnect()
        val services = manager.activeServices.value as RemoteBackendServices
        val credential = checkNotNull(credentials.load(deviceId))

        onHost { host.revoke(credential) }
        val failed = manager.awaitSession<InamiSession.ConnectionFailed>()
        assertEquals(InamiSessionFailure.AUTH_REVOKED, failed.reason)
        assertEquals(InamiDeviceStatus.REVOKED, failed.device.status)
        val requests = onHost { host.requestLog.size }
        delay(300)

        assertEquals(requests, onHost { host.requestLog.size })
        assertEquals(0, backoffs.get())
        assertEquals(0, manager.activeReconnectLoops.value)
        assertNull(credentials.load(deviceId))
        assertEquals(host.songCount(), cache.dao.songCount(deviceId))
        assertEquals(RemoteCapabilities(), services.capabilities.value)
        assertFalse(devices.stored.device(deviceId)!!.paired)
        manager.knownDevices.await { list -> list.single().status == InamiDeviceStatus.REVOKED }
    }

    @Test
    fun forgetRemovesCredentialCacheAndArtworkWhileClearingKeepsPairing() = runBlocking<Unit> {
        val manager = manager()
        manager.pairAndConnect()
        loadArtwork(manager)

        manager.clearCachedData(deviceId)
        assertTrue(artwork.files.isEmpty())
        // Saved songs are cleared only with the device or from their own setting.
        assertTrue(savedCopies.cleared.isEmpty())
        assertNotNull(credentials.load(deviceId))
        assertTrue(devices.stored.device(deviceId)!!.paired)
        assertTrue(manager.activeSession.value is InamiSession.RemoteConnected)
        // The connected device re-snapshots right away.
        awaitSynced()

        loadArtwork(manager)
        cache.dao.queuePlayReport(RemotePlayReportEntity(deviceId, "event-0001", "song", 1, 1_000, true), keep = 500)
        manager.forgetDevice(deviceId)
        assertSame(local, manager.activeServices.value)
        assertEquals(InamiSession.Local(local.key), manager.activeSession.value)
        assertNull(credentials.load(deviceId))
        assertEquals(0, cache.dao.songCount(deviceId))
        assertTrue(artwork.files.isEmpty())
        assertTrue(devices.stored.devices.isEmpty())
        assertEquals(listOf<String?>(deviceId), savedCopies.cleared)
        assertTrue(cache.dao.playReports(deviceId, 10).isEmpty())
        manager.knownDevices.await { it.isEmpty() }
        assertNoPause()
    }

    private suspend fun loadArtwork(manager: DefaultInamiSessionManager) {
        val services = manager.activeServices.value as RemoteBackendServices
        val ref: RemoteArtworkRef = checkNotNull(host.song(songId(1))?.artwork)
        assertNotNull(services.artwork.load(ref, RemoteArtworkSize.SMALL))
        assertEquals(1, artwork.files.size)
    }

    @Test
    fun addressChangesUpdateTheSameDevice() = runBlocking<Unit> {
        val nearby = MutableStateFlow<List<DiscoveredRemoteDevice>>(emptyList())
        val manager = manager(discovery = FixedDiscovery(nearby))
        manager.pairAndConnect(TARGET_A, sync = false)
        manager.useLocalDevice()

        // Rediscovered at a new address: connecting uses it and moves the same device there.
        nearby.value = listOf(DiscoveredRemoteDevice(deviceId, "Galaxy S24+", "ANDROID", TARGET_B))
        manager.connect(deviceId)
        val moved = manager.awaitSession<InamiSession.RemoteConnected>()
        assertEquals(TARGET_B, moved.device.lastTarget)
        val listed = manager.knownDevices.await { list -> list.singleOrNull()?.lastHost == TARGET_B.host }
        assertEquals(deviceId, listed.single().id)

        // Paired again through a manual address: still one device, one credential.
        manager.useLocalDevice()
        nearby.value = emptyList()
        manager.pairAndConnect(TARGET_C, sync = false)
        val stored = devices.stored.devices.single()
        assertEquals(deviceId, stored.id)
        assertEquals(TARGET_C, stored.lastTarget)
        assertEquals(1, credentials.size)
        manager.knownDevices.await { list -> list.size == 1 && list.single().lastHost == TARGET_C.host }
    }

    @Test
    fun startupRestoresTheLastTargetInTheBackgroundAndCanBeCancelled() = runBlocking<Unit> {
        manager().pairAndConnect()
        managers.single().close()

        val gate = CompletableDeferred<Unit>()
        val restored = manager(transportFactory = { GatedTransport(FakeRemoteTransport(host).also { transports += it }, gate) })
        restored.start()

        // Starting never waits for the network: the cached device is shown while it connects.
        val connecting = restored.awaitSession<InamiSession.Connecting>()
        assertEquals(deviceId, connecting.device.id)
        assertEquals(BackendKey.Remote(deviceId), restored.activeServices.value.key)
        assertEquals(host.songCount(), cache.dao.songCount(deviceId))

        // Switching away cancels the pending connect.
        withTimeout(2_000) { restored.useLocalDevice() }
        assertSame(local, restored.activeServices.value)

        restored.connect(deviceId)
        restored.awaitSession<InamiSession.Connecting>()
        gate.complete(Unit)
        restored.awaitSession<InamiSession.RemoteConnected>()
        delay(100)
        assertTrue(restored.activeSession.value is InamiSession.RemoteConnected)
        assertNoPause()
    }

    @Test
    fun aDeviceThatSharesItselfIsNotNearbyToItself() = runBlocking<Unit> {
        val manager = manager(discovery = FixedDiscovery(MutableStateFlow(listOf(
            DiscoveredRemoteDevice("this-pc", "Desk", "WINDOWS", TARGET_A),
            DiscoveredRemoteDevice(deviceId, "Galaxy", "ANDROID", TARGET_B),
        ))))
        assertEquals(listOf(deviceId), manager.knownDevices.await { it.isNotEmpty() }.map { it.id })
    }

    @Test
    fun startupPlaysHereAgainWhenThatIsHowTheDeviceWasUsed() = runBlocking<Unit> {
        val first = manager()
        first.connect(TARGET_A, RemoteSessionMode.PLAY_HERE)
        first.awaitSession<InamiSession.Pairing>()
        onHost { host.approvePairing(host.pendingPairingIds().single()) }
        assertEquals(RemoteSessionMode.PLAY_HERE, first.awaitSession<InamiSession.RemoteConnected>().mode)
        first.close()

        val restored = manager()
        restored.start()
        assertEquals(RemoteSessionMode.PLAY_HERE, restored.awaitSession<InamiSession.RemoteConnected>().mode)
        restored.close()
    }

    @Test
    fun aChoiceMadeWhileRestoringWinsOverTheAutomaticRestore() = runBlocking<Unit> {
        manager().pairAndConnect(sync = false)
        managers.single().close()
        val transportsBefore = transports.size
        val requestsBefore = onHost { host.requestLog.count { it == "bootstrap" || it == "startPairing" } }

        // Restoration suspends while loading the saved credential; the user picks Local meanwhile.
        val gated = GatedCredentialStore(credentials)
        val restarted = manager(credentialStore = gated)
        restarted.start()
        withTimeout(5_000) { gated.waiting.await() }
        val choice = launch(start = CoroutineStart.UNDISPATCHED) { restarted.useLocalDevice() }
        gated.gate.complete(Unit)
        withTimeout(5_000) { choice.join() }
        delay(200)

        assertEquals(InamiSession.Local(local.key), restarted.activeSession.value)
        assertSame(local, restarted.activeServices.value)
        assertNull(devices.stored.lastDeviceId)
        assertEquals(transportsBefore, transports.size)
        assertEquals(requestsBefore, onHost { host.requestLog.count { it == "bootstrap" || it == "startPairing" } })
        assertEquals(0, restarted.activeReconnectLoops.value)
    }

    @Test
    fun playbackOnlySongsResolveLyricsThroughTheirHostId() = runBlocking<Unit> {
        // Playback and lyrics only: nothing is browsable, so queue songs have no cache IDs.
        onHost {
            host.capabilities = FakeRemoteHost.DEFAULT_CAPABILITIES.copy(libraryBrowsing = false, playlistBrowsing = false, history = false)
        }
        val manager = manager()
        manager.pairAndConnect(sync = false)
        val services = manager.activeServices.value as RemoteBackendServices
        val state = services.playback.state.await { it.queue.size == 10 }
        val songId = state.queue[1].id
        assertEquals(RemotePlayerController.stableId(songId(1)), songId)

        val loaded = services.lyrics.load(songId, "", "", "")
        assertTrue(loaded.toString(), loaded is InamiResult.Success && loaded.data != Lyrics.None)
        withTimeout(5_000) { services.lyrics.observeLyrics(songId).first { it != Lyrics.None } }
    }

    @Test
    fun deviceStoreFileNeverContainsTheToken() = runBlocking<Unit> {
        val file = directory.resolve("remote_devices.json")
        val store = FileRemoteDeviceStore(file)
        // The manager tolerates save failures; the recorder surfaces them here instead of a timeout.
        val recorder = RecordingDeviceStore(store)
        val manager = manager(deviceStore = recorder)
        manager.pairAndConnect(sync = false)
        val token = checkNotNull(credentials.load(deviceId)).token
        // The connected device's capabilities are the last registry write.
        withTimeout(5_000) {
            while (store.load().capabilities[deviceId] == null) {
                assertTrue(recorder.failures.toString(), recorder.failures.isEmpty())
                delay(10)
            }
        }
        // No further registry writes may race the raw file reads below.
        manager.close()
        assertTrue(recorder.failures.toString(), recorder.failures.isEmpty())

        val text = file.toFile().readText()
        assertTrue(text.contains(deviceId))
        assertTrue(text.contains(TARGET_A.host))
        assertFalse(text.contains(token))
        assertFalse(text.contains("fake-token"))
        assertFalse(text.contains("c".repeat(43)))

        val loaded = store.load()
        assertEquals(deviceId, loaded.lastDeviceId)
        assertEquals(TARGET_A, loaded.device(deviceId)?.lastTarget)
        assertTrue(loaded.device(deviceId)!!.paired)
        assertEquals(FakeRemoteHost.DEFAULT_CAPABILITIES, loaded.capabilities[deviceId])
        // The pinned public key survives a restart; it is not a secret, unlike the token.
        assertEquals(onHost { host.hostKey.publicKey }, loaded.hostKeys[deviceId])

        file.toFile().writeText("{not json")
        assertTrue(store.load().devices.isEmpty())
    }

    @Test
    fun deviceStoreRemembersProtocolAndSavedLibraryState() = runBlocking<Unit> {
        val store = FileRemoteDeviceStore(directory.resolve("state_devices.json"))
        val manager = manager(deviceStore = store)
        manager.pairAndConnect()
        suspend fun until(check: (RemoteDeviceRegistry) -> Boolean) = withTimeout(5_000) { while (!check(store.load())) delay(10) }
        until { it.cacheStates[deviceId]?.complete == true }
        assertEquals(INAMI_REMOTE_PROTOCOL_VERSION, store.load().protocolVersions[deviceId])
        assertEquals(RemoteDeviceCacheState(complete = true, lastSyncedEpochMs = 1_000L), store.load().cacheStates[deviceId])

        manager.useLocalDevice()
        manager.clearCachedData(deviceId)
        until { deviceId !in it.cacheStates }
        assertEquals(INAMI_REMOTE_PROTOCOL_VERSION, store.load().protocolVersions[deviceId])

        manager.forgetDevice(deviceId)
        until { deviceId !in it.protocolVersions && it.device(deviceId) == null }
    }

    @Test
    fun deviceStoreKeepsConcurrentLoadsAndSavesConsistent() = runBlocking<Unit> {
        val store = FileRemoteDeviceStore(directory.resolve("concurrent_devices.json"))
        val saved = (1..40).map { index ->
            val device = InamiDevice("device-$index", "Device $index", "WINDOWS", "192.168.1.$index", 3001, paired = true)
            RemoteDeviceRegistry(devices = listOf(device), lastDeviceId = device.id)
        }
        val seen = Collections.synchronizedList(mutableListOf<RemoteDeviceRegistry>())

        // Any save or load failure fails this scope with the original exception.
        coroutineScope {
            saved.forEach { registry -> launch(Dispatchers.IO) { store.save(registry) } }
            repeat(40) { launch(Dispatchers.IO) { seen += store.load() } }
        }

        // Every read saw nothing yet or one whole registry, never a partial or foreign mix.
        seen.forEach { registry ->
            assertTrue(registry.toString(), registry.devices.isEmpty() || registry in saved)
        }
        assertTrue(store.load() in saved)
    }

    @Test
    fun thisInstallationNeverListsItselfAsANearbyDevice() = runBlocking<Unit> {
        // A device that both hosts and browses sees its own advertisement under its installation ID.
        val nearby = MutableStateFlow(listOf(
            DiscoveredRemoteDevice(local.key.installationId, "This PC", "WINDOWS", TARGET_A),
            DiscoveredRemoteDevice("other-device", "Other", "ANDROID", TARGET_B),
        ))
        val manager = manager(discovery = FixedDiscovery(nearby))
        val listed = manager.knownDevices.await { it.isNotEmpty() }
        assertEquals(listOf("other-device"), listed.map { it.id })
    }

    @Test
    fun theSelectorShowsWhichPairedDevicesArePlayingWithoutSwitchingToThem() = runBlocking<Unit> {
        val nearby = MutableStateFlow(emptyList<DiscoveredRemoteDevice>())
        val manager = manager(discovery = FixedDiscovery(nearby))
        manager.pairAndConnect(sync = false)
        manager.useLocalDevice()
        manager.awaitSession<InamiSession.Local>()
        onHost { host.play() }
        nearby.value = listOf(DiscoveredRemoteDevice(deviceId, "Galaxy", "ANDROID", TARGET_A))
        manager.knownDevices.await { list -> list.single { it.id == deviceId }.status == InamiDeviceStatus.AVAILABLE }
        assertFalse(manager.knownDevices.value.single().knownPlaying)

        manager.setDiscoveryActive(true)
        manager.knownDevices.await { list -> list.single { it.id == deviceId }.knownPlaying }
        assertSame(local, manager.activeServices.value)
        manager.setDiscoveryActive(false)
        manager.knownDevices.await { list -> !list.single { it.id == deviceId }.knownPlaying }
        assertNoPause()
    }

    @Test
    fun pairingRejectsAHostReportingAnotherIdThanTheChosenDevice() = runBlocking<Unit> {
        val nearby = MutableStateFlow(listOf(DiscoveredRemoteDevice("other-device", "Other", "ANDROID", TARGET_B)))
        val manager = manager(discovery = FixedDiscovery(nearby))
        manager.knownDevices.await { list -> list.singleOrNull()?.id == "other-device" }

        manager.connect("other-device")
        val pairing = manager.awaitSession<InamiSession.Pairing>()
        assertEquals("other-device", pairing.device.id)
        onHost { host.approvePairing(host.pendingPairingIds().single()) }

        val failed = manager.awaitSession<InamiSession.ConnectionFailed>()
        assertEquals(InamiSessionFailure.INVALID_TARGET, failed.reason)
        assertEquals(0, credentials.size)
        assertTrue(devices.stored.devices.isEmpty())
        assertFalse(manager.activeServices.value.key == BackendKey.Remote(deviceId))
    }

    @Test
    fun startupDoesNotRestoreOrPairARevokedDevice() = runBlocking<Unit> {
        val first = manager()
        first.pairAndConnect(sync = false)
        val credential = checkNotNull(credentials.load(deviceId))
        onHost { host.revoke(credential) }
        first.awaitSession<InamiSession.ConnectionFailed>()
        first.close()
        assertEquals(deviceId, devices.stored.lastDeviceId)
        val pairingRequests = onHost { host.requestLog.count { it == "startPairing" } }

        val restarted = manager()
        restarted.start()
        restarted.knownDevices.await { list -> list.singleOrNull()?.status == InamiDeviceStatus.REVOKED }
        delay(200)
        assertEquals(InamiSession.Local(local.key), restarted.activeSession.value)
        assertSame(local, restarted.activeServices.value)
        assertEquals(pairingRequests, onHost { host.requestLog.count { it == "startPairing" } })
    }

    @Test
    fun aBootstrapAnsweredAfterRevocationRestoresNothing() = runBlocking<Unit> {
        val created = Collections.synchronizedList(mutableListOf<HeldBootstrapTransport>())
        val manager = manager(transportFactory = {
            HeldBootstrapTransport(FakeRemoteTransport(host).also { transports += it }).also { created += it }
        })
        manager.pairAndConnect()
        val transport = created.single()
        val services = manager.activeServices.value as RemoteBackendServices

        // Clearing the cache re-reads bootstrap; hold its successful answer until after revocation.
        transport.hold = true
        manager.clearCachedData(deviceId)
        withTimeout(5_000) { transport.waiting.await() }
        val credential = checkNotNull(credentials.load(deviceId))
        onHost { host.revoke(credential) }
        manager.awaitSession<InamiSession.ConnectionFailed>()
        transport.release.complete(Unit)
        delay(300)

        assertEquals(RemoteCapabilities(), services.capabilities.value)
        assertNull(devices.stored.capabilities[deviceId])
        assertFalse(devices.stored.device(deviceId)!!.paired)
        val session = manager.activeSession.value as InamiSession.ConnectionFailed
        assertEquals(InamiSessionFailure.AUTH_REVOKED, session.reason)
    }

    private inline fun <reified T : Any> recording(name: String): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.getOrNull(0)
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "recording $name"
                // Like a real player, the state flows exist; Play here's reporter and controls read them.
                "getState", "getStructuralState" -> if (name == "player") localPlayerState else null
                "getPositionState" -> if (name == "player") localPositionState else null
                else -> {
                    localCalls += "$name.${method.name}"
                    if (method.name == "setQueueAt") handedOver.addAll(args!!)
                    null
                }
            }
        } as T

    /** Passes everything through and keeps every save failure for the test to report. */
    private class RecordingDeviceStore(private val delegate: RemoteDeviceStore) : RemoteDeviceStore {
        val failures = Collections.synchronizedList(mutableListOf<Throwable>())

        override suspend fun load(): RemoteDeviceRegistry = delegate.load()

        override suspend fun save(registry: RemoteDeviceRegistry) {
            try {
                delegate.save(registry)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                failures += error
                throw error
            }
        }
    }

    private class MemoryDeviceStore : RemoteDeviceStore {
        @Volatile var stored = RemoteDeviceRegistry()

        override suspend fun load(): RemoteDeviceRegistry = stored

        override suspend fun save(registry: RemoteDeviceRegistry) {
            stored = registry
        }
    }

    private class MemoryArtworkStore : RemoteArtworkFileStore {
        val files = ConcurrentHashMap<String, ByteArray>()

        override suspend fun exists(name: String): Boolean = files.containsKey(name)

        override suspend fun write(name: String, bytes: ByteArray) {
            files[name] = bytes
        }

        override suspend fun delete(name: String) {
            files.remove(name)
        }

        override fun uri(name: String): String = "memory:$name"
    }

    private class FixedDiscovery(override val nearby: StateFlow<List<DiscoveredRemoteDevice>>) : RemoteDiscovery

    /** Holds every connect until [gate] opens, like a host that is slow to answer at startup. */
    private class GatedTransport(
        private val delegate: FakeRemoteTransport,
        private val gate: CompletableDeferred<Unit>,
    ) : RemoteTransport by delegate {
        override suspend fun connect(target: RemoteTarget, credential: RemoteCredential): RemoteResult<RemoteBootstrap> {
            gate.await()
            return delegate.connect(target, credential)
        }
    }

    /** Every credential load waits for [gate]; [waiting] completes when the first load starts. */
    private class GatedCredentialStore(private val delegate: RemoteCredentialStore) : RemoteCredentialStore by delegate {
        val waiting = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()

        override suspend fun load(deviceId: String): RemoteCredential? {
            waiting.complete(Unit)
            gate.await()
            return delegate.load(deviceId)
        }
    }

    /** Answers bootstrap at once from the host but, while [hold] is set, returns it only after [release]. */
    private class HeldBootstrapTransport(private val delegate: FakeRemoteTransport) : RemoteTransport by delegate {
        @Volatile var hold = false
        val waiting = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()

        override suspend fun bootstrap(): RemoteResult<RemoteBootstrap> {
            val result = delegate.bootstrap()
            if (hold) {
                waiting.complete(Unit)
                release.await()
            }
            return result
        }
    }

    private companion object {
        val TARGET_A = RemoteTarget("192.168.1.82", 3001)
        val TARGET_B = RemoteTarget("192.168.1.90", 3001)
        val TARGET_C = RemoteTarget("galaxy.local", 3001)
    }
}

private class RecordingSavedCopies : RemoteSavedCopies {
    val cleared = mutableListOf<String?>()
    override suspend fun find(deviceId: String, songId: String): SavedCopy? = null
    override suspend fun save(context: RemoteBackendContext, songId: String, deviceName: String): SavedCopy = error("Not used")
    override suspend fun clear(deviceId: String?) { cleared += deviceId }
    override suspend fun usedBytes(): Long = 0
}

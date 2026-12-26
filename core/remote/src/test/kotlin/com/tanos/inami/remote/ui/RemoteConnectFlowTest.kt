package com.tanos.inami.remote.ui

import com.tanos.inami.remote.session.RemoteSessionMode
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.HomeStatsRepository
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.remote.backend.RemoteArtworkRepository
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.session.BackendKey
import com.tanos.inami.remote.session.DefaultInamiSessionManager
import com.tanos.inami.remote.session.InamiBackendServices
import com.tanos.inami.remote.session.InamiDevice
import com.tanos.inami.remote.session.InamiDeviceStatus
import com.tanos.inami.remote.session.InamiSession
import com.tanos.inami.remote.session.InamiSessionFailure
import com.tanos.inami.remote.session.InamiSessionManager
import com.tanos.inami.remote.session.RemoteTarget
import java.io.IOException
import java.util.Collections
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteConnectFlowTest {
    private val phoneA = InamiDevice("device-a", "Galaxy S24+", "ANDROID", "192.168.1.82", 3001, paired = true)
    private val phoneB = InamiDevice("device-b", "Pixel 9", "ANDROID", "192.168.1.90", 3001, paired = true)
    private val local = InamiSession.Local(BackendKey.Local("this-pc"))

    /** Unconfined: every session change is applied before the setter returns, so checks are deterministic. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After
    fun cleanup() {
        scope.cancel()
    }

    private suspend fun RemoteConnectFlow.await(predicate: (ConnectFlowScreen) -> Boolean): ConnectFlowScreen =
        withTimeout(5_000) { screen.first(predicate) }

    private fun RemoteConnectFlow.record(): List<ConnectFlowScreen> {
        val seen = Collections.synchronizedList(mutableListOf<ConnectFlowScreen>())
        scope.launch { screen.collect { seen += it } }
        return seen
    }

    @Test
    fun anAlreadyConnectedDeviceNeverCompletesAnAttemptForAnother() = runBlocking<Unit> {
        val manager = FakeSessionManager(InamiSession.RemoteConnected(phoneA))
        manager.gate = CompletableDeferred()
        val flow = RemoteConnectFlow(manager, scope)
        val seen = flow.record()

        flow.connect(phoneB)
        // The manager has not switched yet: still connected to A, but the attempt is for B.
        assertEquals(ConnectFlowScreen.Waiting("Pixel 9", code = null), flow.screen.value)
        manager.session.value = InamiSession.Connecting(phoneB)
        manager.session.value = InamiSession.Pairing(phoneB, "381294")
        assertEquals(ConnectFlowScreen.Waiting("Pixel 9", "381294"), flow.screen.value)
        manager.gate?.complete(Unit)
        assertFalse(seen.toString(), ConnectFlowScreen.Done in seen)

        manager.session.value = InamiSession.RemoteConnected(phoneB)
        flow.await { it == ConnectFlowScreen.Done }
        assertEquals(listOf("connect:device-b"), manager.calls)
    }

    @Test
    fun choosingTheConnectedDeviceCompletesAtOnce() = runBlocking<Unit> {
        val manager = FakeSessionManager(InamiSession.RemoteConnected(phoneA))
        val flow = RemoteConnectFlow(manager, scope)
        assertEquals(ConnectFlowScreen.Form(null), flow.screen.value)

        flow.connect(phoneA)
        flow.await { it == ConnectFlowScreen.Done }
    }

    @Test
    fun aManualAddressFinishesWhenThePairedDeviceAtThatAddressConnects() = runBlocking<Unit> {
        val manager = FakeSessionManager(InamiSession.RemoteConnected(phoneA))
        val flow = RemoteConnectFlow(manager, scope)
        val target = RemoteTarget("192.168.1.50", 3001)

        flow.connect(target)
        assertEquals(ConnectFlowScreen.Waiting("192.168.1.50:3001", code = null), flow.screen.value)
        val provisional = InamiDevice(DefaultInamiSessionManager.PROVISIONAL_PREFIX + target.authority, target.host, "UNKNOWN")
            .withEndpoint(target)
        manager.session.value = InamiSession.Pairing(provisional, "123456")
        assertEquals(ConnectFlowScreen.Waiting("192.168.1.50", "123456"), flow.screen.value)
        manager.session.value = InamiSession.RemoteConnected(phoneB.withEndpoint(target))
        flow.await { it == ConnectFlowScreen.Done }
        assertEquals(listOf("connectTarget:192.168.1.50:3001"), manager.calls)
    }

    @Test
    fun adoptsAPairingStartedElsewhere() = runBlocking<Unit> {
        val target = RemoteTarget("192.168.1.50", 3001)
        val provisional = InamiDevice(DefaultInamiSessionManager.PROVISIONAL_PREFIX + target.authority, target.host, "UNKNOWN")
            .withEndpoint(target)
        val manager = FakeSessionManager(InamiSession.Pairing(provisional, "654321"))
        val flow = RemoteConnectFlow(manager, scope)

        assertEquals(ConnectFlowScreen.Waiting("192.168.1.50", "654321"), flow.screen.value)
        manager.session.value = InamiSession.RemoteConnected(phoneB.withEndpoint(target))
        flow.await { it == ConnectFlowScreen.Done }

        // A known device connecting from the selector is followed by its ID.
        val second = FakeSessionManager(InamiSession.Connecting(phoneA))
        val followed = RemoteConnectFlow(second, scope)
        assertEquals(ConnectFlowScreen.Waiting("Galaxy S24+", code = null), followed.screen.value)
        second.session.value = InamiSession.RemoteConnected(phoneA)
        followed.await { it == ConnectFlowScreen.Done }
    }

    @Test
    fun offlineAndReconnectingStayVisibleForTheChosenDevice() = runBlocking<Unit> {
        val manager = FakeSessionManager(local)
        val flow = RemoteConnectFlow(manager, scope)
        flow.connect(phoneA)

        manager.session.value = InamiSession.RemoteOfflineCache(phoneA.copy(status = InamiDeviceStatus.OFFLINE))
        assertEquals(ConnectFlowScreen.Unreachable("Galaxy S24+", reconnecting = false), flow.screen.value)
        manager.session.value = InamiSession.RemoteReconnecting(phoneA, attempt = 2)
        assertEquals(ConnectFlowScreen.Unreachable("Galaxy S24+", reconnecting = true), flow.screen.value)
        manager.session.value = InamiSession.ConnectionFailed(phoneA, InamiSessionFailure.HOST_OFFLINE)
        assertEquals(
            ConnectFlowScreen.Form(RemoteErrorMessages.forFailure(InamiSessionFailure.HOST_OFFLINE, "Galaxy S24+")),
            flow.screen.value,
        )
        // Another device's failure says nothing about this attempt.
        flow.connect(phoneB)
        manager.session.value = InamiSession.ConnectionFailed(phoneA, InamiSessionFailure.AUTH_REVOKED)
        assertEquals(ConnectFlowScreen.Waiting("Pixel 9", code = null), flow.screen.value)
    }

    @Test
    fun aFailedConnectCallShowsAnErrorAndNeverCompletes() = runBlocking<Unit> {
        val manager = FakeSessionManager(InamiSession.RemoteConnected(phoneA))
        manager.failure = IOException("disk details must not be shown")
        val flow = RemoteConnectFlow(manager, scope)
        val seen = flow.record()

        flow.connect(phoneB)
        val screen = flow.await { it is ConnectFlowScreen.Form && it.failure != null } as ConnectFlowScreen.Form
        assertEquals(RemoteErrorMessages.forAction(RemoteSessionAction.CONNECT), screen.failure)
        assertFalse(screen.failure!!.contains("disk"))
        assertFalse(ConnectFlowScreen.Done in seen)
    }

    @Test
    fun cancelReturnsToThisDeviceAndDoesNotReadoptTheCancelledPairing() = runBlocking<Unit> {
        val manager = FakeSessionManager(InamiSession.Pairing(phoneB, "111222"))
        manager.gate = CompletableDeferred()
        val flow = RemoteConnectFlow(manager, scope)
        assertEquals(ConnectFlowScreen.Waiting("Pixel 9", "111222"), flow.screen.value)

        flow.cancel()
        // Still pairing until the manager switches, but the flow no longer follows it.
        assertEquals(ConnectFlowScreen.Form(null), flow.screen.value)
        manager.gate?.complete(Unit)
        manager.session.value = local
        assertEquals(ConnectFlowScreen.Form(null), flow.screen.value)
        assertEquals(listOf("useLocal"), manager.calls)

        // A later pairing started elsewhere is followed again.
        manager.session.value = InamiSession.Pairing(phoneA, "333444")
        assertEquals(ConnectFlowScreen.Waiting("Galaxy S24+", "333444"), flow.screen.value)
    }

    @Test
    fun sessionActionsReportFailureInsteadOfSuccess() = runBlocking<Unit> {
        val manager = FakeSessionManager(InamiSession.RemoteConnected(phoneA))
        assertNull(runSessionAction(RemoteSessionAction.FORGET) { manager.forgetDevice("device-a") })

        manager.failure = IOException("C:\\Users\\private\\cache.db locked")
        val forget = runSessionAction(RemoteSessionAction.FORGET) { manager.forgetDevice("device-a") }
        val clear = runSessionAction(RemoteSessionAction.CLEAR_CACHE) { manager.clearCachedData("device-a") }
        val disconnect = runSessionAction(RemoteSessionAction.DISCONNECT) { manager.disconnectRemote() }
        assertEquals(RemoteErrorMessages.forAction(RemoteSessionAction.FORGET), forget)
        assertEquals(RemoteErrorMessages.forAction(RemoteSessionAction.CLEAR_CACHE), clear)
        assertEquals(RemoteErrorMessages.forAction(RemoteSessionAction.DISCONNECT), disconnect)
        listOf(forget, clear, disconnect).forEach { assertFalse(it!!.contains("private")) }

        var cancelled = false
        try {
            runSessionAction(RemoteSessionAction.CONNECT) { throw CancellationException("stop") }
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }

    /** Session manager whose state the test drives; calls can be held on [gate] or fail with [failure]. */
    private class FakeSessionManager(initial: InamiSession) : InamiSessionManager {
        val session = MutableStateFlow(initial)
        val calls: MutableList<String> = Collections.synchronizedList(mutableListOf())
        @Volatile var gate: CompletableDeferred<Unit>? = null
        @Volatile var failure: Exception? = null

        override val activeSession: StateFlow<InamiSession> = session
        override val activeServices: StateFlow<InamiBackendServices> = MutableStateFlow(NoServices)
        override val knownDevices: StateFlow<List<InamiDevice>> = MutableStateFlow(emptyList())

        override suspend fun useLocalDevice() = call("useLocal")

        override suspend fun connect(deviceId: String, mode: RemoteSessionMode) = call("connect:$deviceId")

        override suspend fun connect(target: RemoteTarget, mode: RemoteSessionMode) = call("connectTarget:${target.authority}")

        override suspend fun disconnectRemote() = call("disconnect")

        override suspend fun forgetDevice(deviceId: String) = call("forget:$deviceId")

        override suspend fun clearCachedData(deviceId: String) = call("clear:$deviceId")

        private suspend fun call(name: String) {
            calls += name
            gate?.await()
            failure?.let { throw it }
        }
    }

    private object NoServices : InamiBackendServices {
        override val key: BackendKey get() = BackendKey.Local("this-pc")
        override val playback: PlayerController get() = error("unused")
        override val music: MusicRepository get() = error("unused")
        override val playlists: PlaylistRepository get() = error("unused")
        override val favorites: FavoritesRepository get() = error("unused")
        override val lyrics: LyricsRepository get() = error("unused")
        override val homeStats: HomeStatsRepository get() = error("unused")
        override val artwork: RemoteArtworkRepository? get() = null
        override val capabilities: StateFlow<RemoteCapabilities> get() = error("unused")
    }
}

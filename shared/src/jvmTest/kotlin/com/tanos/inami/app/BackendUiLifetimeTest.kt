package com.tanos.inami.app

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.tanos.inami.data.*
import com.tanos.inami.feature.shell.nav.*
import com.tanos.inami.remote.desktop.DesktopRemoteSettingsController
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.session.*
import java.lang.reflect.Proxy
import java.util.UUID
import java.util.prefs.Preferences
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test

class BackendUiLifetimeTest {
    private val calls = mutableListOf<String>()

    private inline fun <reified T : Any> stub(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> T::class.java.simpleName
                else -> { calls += method.name; null }
            }
        } as T

    private fun backend(key: BackendKey): InamiBackendServices = object : InamiBackendServices {
        override val key = key
        override val playback = stub<PlayerController>()
        override val music = stub<MusicRepository>()
        override val playlists = stub<PlaylistRepository>()
        override val favorites = stub<FavoritesRepository>()
        override val lyrics = stub<LyricsRepository>()
        override val homeStats = stub<HomeStatsRepository>()
        override val artwork = null
        override val capabilities = MutableStateFlow(LocalBackendServices.LOCAL_CAPABILITIES)
    }

    private class ClearedProbe : ViewModel() {
        var cleared = false
        override fun onCleared() { cleared = true }
    }

    private class Selection { var ids = setOf<Long>(); var detail: Long? = null }

    @Test
    fun actualCompositionClearsStoresAndSelectionsIncludingSameDeviceReplacement() = runBlocking {
        val local = backend(BackendKey.Local("pc"))
        val remote = backend(BackendKey.Remote("phone"))
        val replacement = backend(BackendKey.Remote("phone"))
        val state = MutableStateFlow(local)
        val manager = Proxy.newProxyInstance(InamiSessionManager::class.java.classLoader,
            arrayOf(InamiSessionManager::class.java)) { _, method, _ ->
            check(method.name == "getActiveServices") { "UI must not command the player or manager here" }
            state
        } as InamiSessionManager
        val base = AppDependencies(
            backendServices = local, musicRepository = local.music, playerController = local.playback,
            playlistRepository = local.playlists, favoritesRepository = local.favorites,
            lyricsRepository = local.lyrics, homeStatsRepository = local.homeStats,
            libraryManager = stub(), shareService = stub(), metadataService = stub(),
            streamingService = stub(), telemetryRepository = stub(), settingsRuntime = stub(),
        )
        val frameClock = BroadcastFrameClock()
        val recomposer = Recomposer(coroutineContext + frameClock)
        val runner = launch(frameClock) { recomposer.runRecomposeAndApplyChanges() }
        val composition = Composition(object : AbstractApplier<Unit>(Unit) {
            override fun insertTopDown(index: Int, instance: Unit) {}
            override fun insertBottomUp(index: Int, instance: Unit) {}
            override fun move(from: Int, to: Int, count: Int) {}
            override fun remove(index: Int, count: Int) {}
            override fun onClear() {}
        }, recomposer)
        var rendered: AppDependencies? = null
        var selection: Selection? = null
        var probe: ClearedProbe? = null
        var dialog: Any? = null
        var folders: com.tanos.inami.feature.library.browse.FolderNavigation? = null
        try {
            composition.setContent {
                val services by manager.activeServices.collectAsState()
                val connectionDialog = remember { Any() }
                BackendScope(base, services) { dependencies ->
                    val remembered = remember { Selection() }
                    val folderNavigation = com.tanos.inami.feature.library.browse.rememberFolderNavigation(services.music)
                    val viewModel = remember { ClearedProbe() }
                    val owner = LocalViewModelStoreOwner.current!!
                    DisposableEffect(owner) {
                        owner.viewModelStore.put("probe", viewModel)
                        onDispose {}
                    }
                    SideEffect {
                        rendered = dependencies; selection = remembered; probe = viewModel; dialog = connectionDialog
                        folders = folderNavigation
                    }
                }
            }
            suspend fun awaitBackend(backend: InamiBackendServices) = withTimeout(5_000) {
                while (rendered?.backendServices !== backend) {
                    yield()
                    Snapshot.sendApplyNotifications()
                    frameClock.sendFrame(System.nanoTime())
                    delay(5)
                }
            }
            awaitBackend(local)
            val originalDialog = dialog
            val localProbe = probe!!
            folders!!.open(11); folders!!.open(22); folders!!.up()
            assertEquals(11L, folders!!.selected)
            folders!!.root(); assertNull(folders!!.selected)
            folders!!.open(33)
            selection!!.ids = setOf(9L); selection!!.detail = 14
            state.value = remote
            awaitBackend(remote)
            assertTrue(localProbe.cleared)
            assertNull(folders!!.selected)
            folders!!.open(44)
            assertTrue(selection!!.ids.isEmpty()); assertNull(selection!!.detail)
            assertSame(originalDialog, dialog)
            assertSame(remote.playback, rendered!!.playerController)
            assertSame(remote.music, rendered!!.musicRepository)
            assertSame(remote.playlists, rendered!!.playlistRepository)
            assertSame(remote.favorites, rendered!!.favoritesRepository)
            assertSame(remote.lyrics, rendered!!.lyricsRepository)
            assertSame(remote.homeStats, rendered!!.homeStatsRepository)
            assertNull(rendered!!.libraryManager); assertNull(rendered!!.shareService)
            assertNull(rendered!!.metadataService); assertNull(rendered!!.streamingService)
            assertNull(rendered!!.telemetryRepository); assertNull(rendered!!.settingsRuntime)
            assertSame(base, rendered!!.localSettingsDependencies)
            val remoteProbe = probe!!
            state.value = replacement
            awaitBackend(replacement)
            assertTrue(remoteProbe.cleared)
            assertNull(folders!!.selected)
            folders!!.open(55)
            assertNotSame(remoteProbe, probe)
            val replacementProbe = probe!!
            state.value = local
            awaitBackend(local)
            assertSame(base, rendered)
            assertNull(folders!!.selected)
            assertTrue(replacementProbe.cleared)
            assertSame(originalDialog, dialog)
            assertTrue("Switching must never call pause, release or any local service: $calls", calls.isEmpty())
        } finally {
            composition.dispose()
            recomposer.close()
            runner.cancelAndJoin()
        }
        assertTrue(probe!!.cleared)
    }

    /** A screen's ViewModel saving an edit, like a playlist rename dialog's. */
    private class EditProbe(private val playlists: PlaylistRepository) : ViewModel() {
        var edit: Job? = null
        fun rename(id: Long, name: String) {
            edit = viewModelScope.launch { playlists.renamePlaylist(id, name) }
        }
    }

    @Test
    fun anEditStartedOnOneLibraryIsCancelledBySwitchingAndNeverReachesTheNext() = runBlocking {
        // G24: the other device is slow to answer, and the user switches back to this device meanwhile.
        val entered = CompletableDeferred<Unit>()
        val renames = mutableListOf<String>()
        val slowPlaylists = object : PlaylistRepository by stub<PlaylistRepository>() {
            override suspend fun renamePlaylist(playlistId: Long, name: String) {
                renames += "remote:$name"
                entered.complete(Unit)
                awaitCancellation()
            }
        }
        val local = backend(BackendKey.Local("pc"))
        val remote = object : InamiBackendServices by backend(BackendKey.Remote("phone")) {
            override val playlists = slowPlaylists
        }
        val state = MutableStateFlow<InamiBackendServices>(remote)
        val base = AppDependencies(backendServices = local, musicRepository = local.music, playerController = local.playback,
            playlistRepository = local.playlists, favoritesRepository = local.favorites, lyricsRepository = local.lyrics,
            homeStatsRepository = local.homeStats)
        val frameClock = BroadcastFrameClock()
        val recomposer = Recomposer(coroutineContext + frameClock)
        val runner = launch(frameClock) { recomposer.runRecomposeAndApplyChanges() }
        val composition = Composition(object : AbstractApplier<Unit>(Unit) {
            override fun insertTopDown(index: Int, instance: Unit) {}
            override fun insertBottomUp(index: Int, instance: Unit) {}
            override fun move(from: Int, to: Int, count: Int) {}
            override fun remove(index: Int, count: Int) {}
            override fun onClear() {}
        }, recomposer)
        var rendered: AppDependencies? = null
        var probe: EditProbe? = null
        try {
            composition.setContent {
                val services by state.collectAsState()
                BackendScope(base, services) { dependencies ->
                    val owner = LocalViewModelStoreOwner.current!!
                    val viewModel = remember(owner) {
                        EditProbe(dependencies.playlistRepository!!).also { owner.viewModelStore.put("edit", it) }
                    }
                    SideEffect { rendered = dependencies; probe = viewModel }
                }
            }
            suspend fun awaitBackend(backend: InamiBackendServices) = withTimeout(5_000) {
                while (rendered?.backendServices !== backend) {
                    yield()
                    Snapshot.sendApplyNotifications()
                    frameClock.sendFrame(System.nanoTime())
                    delay(5)
                }
            }
            awaitBackend(remote)
            val remoteEdit = probe!!
            remoteEdit.rename(3, "Road trip")
            withTimeout(5_000) { entered.await() }

            state.value = local
            awaitBackend(local)
            withTimeout(5_000) { remoteEdit.edit!!.join() }
            assertTrue("The edit must be cancelled with its library", remoteEdit.edit!!.isCancelled)
            assertEquals(listOf("remote:Road trip"), renames)
            assertNotSame(remoteEdit, probe)
            assertFalse("This device's playlists must not get the other device's edit: $calls", "renamePlaylist" in calls)
        } finally {
            composition.dispose()
            recomposer.close()
            runner.cancelAndJoin()
        }
    }

    @Test
    fun detailsReturnToRootAndUnsupportedRemoteDestinationsReturnHome() {
        val policy = BackendUiPolicy(true, RemoteCapabilities(libraryBrowsing = true, playlistBrowsing = true), true)
        assertEquals(Albums, backendRoot(AlbumDetail("9"), policy))
        assertEquals(Artists, backendRoot(ArtistLocalSongs(7, "Artist"), policy))
        assertEquals(Playlists, backendRoot(PlaylistDetail(3), policy))
        assertEquals(Home, backendRoot(Downloads, policy))
        assertEquals(Home, backendRoot(Tracks, policy.copy(capabilities = RemoteCapabilities())))
        assertEquals(Settings, backendRoot(Settings, policy))
        assertTrue(backendSupports(Folders, policy))
        assertEquals(Home, backendRoot(Folders, policy.copy(capabilities = RemoteCapabilities())))
        assertTrue(backendSupports(Folders, BackendUiPolicy()))
        assertFalse(backendSupports(TagEditor(5), policy))
    }

    @Test
    fun reconnectPreferencesPersistAndDiscoveryRemainsActiveForOtherVisibleOwners() {
        val preferences = Preferences.userRoot().node("inami-remote-test-" + UUID.randomUUID())
        val retry = MutableStateFlow(true)
        val changes = mutableListOf<Boolean>()
        val manager = Proxy.newProxyInstance(InamiSessionManager::class.java.classLoader,
            arrayOf(InamiSessionManager::class.java)) { _, method, args ->
            when (method.name) {
                "getReconnectAutomatically" -> retry
                "setReconnectAutomatically" -> { retry.value = args!![0] as Boolean; changes += retry.value; null }
                else -> error("Unexpected startup side effect: " + method.name)
            }
        } as InamiSessionManager
        try {
            val discovery = mutableListOf<Boolean>()
            val first = DesktopRemoteSettingsController(manager, "PC", preferences, discovery::add)
            assertTrue(first.restoreLastDevice.value); assertTrue(first.reconnectAutomatically.value)
            first.setRestoreLastDevice(false); first.setReconnectAutomatically(false)
            val reopened = DesktopRemoteSettingsController(manager, "PC", preferences, discovery::add)
            assertFalse(reopened.restoreLastDevice.value); assertFalse(reopened.reconnectAutomatically.value)
            assertEquals(listOf(true, false, false), changes)
            reopened.setDiscoveryActive(true); reopened.setDiscoveryActive(true)
            reopened.setDiscoveryActive(false)
            assertTrue(discovery.last())
            reopened.setDiscoveryActive(false)
            assertFalse(discovery.last())
        } finally { preferences.removeNode() }
    }
}

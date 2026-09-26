package com.tanos.inami.remote.session

import com.tanos.inami.app.AppDependencies
import com.tanos.inami.data.DesktopFavoritesRepository
import com.tanos.inami.data.DesktopMusicRepository
import com.tanos.inami.data.DesktopPlaylistRepository
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.HomeStatsRepository
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.createDesktopInamiDatabase
import com.tanos.inami.remote.backend.RemoteArtworkFileStore
import com.tanos.inami.remote.backend.RemoteBackendException
import com.tanos.inami.remote.cache.RoomRemoteCacheStore
import com.tanos.inami.remote.cache.createDesktopRemoteCacheDatabase
import com.tanos.inami.remote.protocol.RemoteClientInfo
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemotePlatform
import com.tanos.inami.remote.transport.FakeRemoteHost
import com.tanos.inami.remote.transport.FakeRemoteTransport
import com.tanos.inami.remote.transport.InMemoryRemoteCredentialStore
import com.tanos.inami.remote.transport.RemoteFixtureLibrary
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.StructuralPlaybackState
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G23: another device's library never reaches this device's own library. The local side is the real desktop
 * database, playlists and favourites, and the other device's cache IDs start at 1 like this device's song IDs,
 * so an action that went to the wrong backend would change a real local row. Both ways screens reach a
 * backend are used: the switching repositories (Android) and `AppDependencies.forBackend` (desktop).
 */
class RemoteLocalLibraryIsolationTest {
    private val directory = Files.createTempDirectory("inami-remote-isolation-")
    private val localDatabase = createDesktopInamiDatabase(directory.resolve(InamiDatabase.NAME).toString())
    private val remoteDatabase = createDesktopRemoteCacheDatabase(directory)
    private val cache = RoomRemoteCacheStore(remoteDatabase.remoteDao())
    private val host = FakeRemoteHost(RemoteFixtureLibrary.generate(seed = 9, songCount = 50))

    /** Manager and host share one thread, like the single-threaded fake host expects. */
    private val executor = Executors.newSingleThreadExecutor()
    private val dispatcher = executor.asCoroutineDispatcher()
    private val observers = CoroutineScope(SupervisorJob() + dispatcher)

    private val localPlayerCalls = Collections.synchronizedList(mutableListOf<String>())
    private val playerState = MutableStateFlow(PlaybackState())
    private val structuralState = MutableStateFlow(StructuralPlaybackState())
    private val positionState = MutableStateFlow(PlaybackPositionState())
    private val localFavorites = DesktopFavoritesRepository(directory.resolve("favorites.json"))
    private val localPlaylists = DesktopPlaylistRepository(localDatabase.playlistDao(), localDatabase.songDao())
    private val local = LocalBackendServices(
        key = BackendKey.Local("this-pc"),
        playback = recording(localPlayerCalls),
        music = DesktopMusicRepository(localDatabase.songDao(), localDatabase.albumDao(), localDatabase.artistDao(),
            localDatabase.genreDao(), localDatabase.metadataCacheDao()),
        playlists = localPlaylists,
        favorites = localFavorites,
        lyrics = recording<LyricsRepository>(mutableListOf()),
        homeStats = recording<HomeStatsRepository>(mutableListOf()),
    )
    private val manager = DefaultInamiSessionManager(
        local = local,
        client = RemoteClientInfo(id = "this-pc", name = "Desk", platform = RemotePlatform.WINDOWS),
        cache = cache,
        credentials = InMemoryRemoteCredentialStore(),
        deviceStore = object : RemoteDeviceStore {
            @Volatile var stored = RemoteDeviceRegistry()
            override suspend fun load() = stored
            override suspend fun save(registry: RemoteDeviceRegistry) { stored = registry }
        },
        artworkFiles = object : RemoteArtworkFileStore {
            val files = ConcurrentHashMap<String, ByteArray>()
            override suspend fun exists(name: String) = files.containsKey(name)
            override suspend fun write(name: String, bytes: ByteArray) { files[name] = bytes }
            override suspend fun delete(name: String) { files.remove(name) }
            override fun uri(name: String) = "memory:$name"
        },
        transportFactory = { FakeRemoteTransport(host) },
        newClientSecret = { "c".repeat(43) },
        wallClockMs = { 1_000L },
        monotonicClockMs = { 0L },
        dispatcher = dispatcher,
        pairingPollIntervalMs = 10,
        pairingTimeoutMs = 5_000,
    )

    @After
    fun cleanup() {
        manager.close()
        observers.cancel()
        runBlocking { delay(50) }
        localDatabase.close()
        remoteDatabase.close()
        executor.shutdownNow()
        directory.toFile().deleteRecursively()
    }

    private suspend fun localSong(title: String) = localDatabase.songDao().insert(
        SongEntity(mediaUri = "file:///C:/Music/$title.mp3", displayName = title, title = title, artist = "Local",
            album = "Mine", durationMs = 1_000))

    @Test fun actionsOnAnotherDevicesLibraryNeverChangeThisDevicesLibrary() = runBlocking<Unit> {
        val mine = listOf(localSong("Local one"), localSong("Local two"), localSong("Local three"))
        assertEquals(listOf(1L, 2L, 3L), mine)
        val localMix = localPlaylists.createPlaylist("Local mix")
        localPlaylists.addToPlaylist(localMix, listOf(1L))
        localFavorites.setFavorite(2L, true)
        val before = snapshot()

        // Pair with the other device and mirror its library.
        manager.connect(RemoteTarget("192.168.1.82", 3001))
        withTimeout(10_000) { manager.activeSession.first { it is InamiSession.Pairing } }
        withContext(dispatcher) { host.approvePairing(host.pendingPairingIds().single()) }
        withTimeout(10_000) { manager.activeSession.first { it is InamiSession.RemoteConnected } }
        withTimeout(20_000) { while (cache.dao.songCount(host.device.id) < host.songCount()) delay(10) }

        val switching = SwitchingBackend(manager.activeServices, observers)
        val desktop = AppDependencies(musicRepository = local.music, playlistRepository = local.playlists,
            favoritesRepository = local.favorites, playerController = local.playback, backendServices = local)
            .forBackend(manager.activeServices.value)
        for ((label, music, playlists, favorites, player) in listOf(
            Graph("switching", switching.music, switching.playlists, switching.favorites, switching.playback),
            Graph("desktop", desktop.musicRepository!!, desktop.playlistRepository!!, desktop.favoritesRepository!!,
                desktop.playerController!!),
        )) {
            // IDs 1 to 3 name the other device's songs now, not this device's.
            assertNotEquals(label, "Local one", music.getSong(1L)?.title)
            favorites.setFavorite(1L, true)
            favorites.setFavorite(3L, true)
            val theirs = playlists.createPlaylist("Made on the other device ($label)")
            playlists.addToPlaylist(theirs, listOf(1L, 2L))
            playlists.renamePlaylist(theirs, "Renamed ($label)")
            // The other device doesn't allow file actions here; nothing is deleted anywhere.
            val refused = runCatching { music.recycleSongs(listOf(1L, 2L)) }.exceptionOrNull()
            assertEquals(label, RemoteErrorCode.PERMISSION_DENIED, (refused as RemoteBackendException).code)
            assertFalse(label, music.deleteSongsFromDevice(listOf(3L)))
            player.pause()
            player.play()
        }
        withTimeout(5_000) { while ("pause" !in host.requestLog) delay(10) }

        manager.useLocalDevice()
        withTimeout(10_000) { manager.activeSession.first { it is InamiSession.Local } }
        assertEquals(before, snapshot())
        assertEquals("Local one", switching.music.getSong(1L)?.title)
        // Controlling the other device never used this device's player.
        assertTrue(localPlayerCalls.toString(), localPlayerCalls.none { !it.startsWith("get") })
    }

    private data class Graph(
        val label: String,
        val music: MusicRepository,
        val playlists: PlaylistRepository,
        val favorites: FavoritesRepository,
        val player: PlayerController,
    )

    /** Everything a stray write could change in this device's library. */
    private suspend fun snapshot(): List<Any?> {
        val songs = localDatabase.songDao().getByIds(listOf(1L, 2L, 3L, 4L)).map { Triple(it.id, it.title, it.isDeleted) }
        val playlists = localPlaylists.observePlaylists().first().map { it.name to localPlaylists.observePlaylistTracks(it.id).first().map { s -> s.id } }
        return listOf(songs, localDatabase.songDao().activeCount(), playlists, localFavorites.observeFavorites().first())
    }

    private inline fun <reified T : Any> recording(calls: MutableList<String>): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.getOrNull(0)
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "recording ${T::class.simpleName}"
                // The switching player follows the local player's state back after a switch.
                "getState" -> playerState
                "getStructuralState" -> structuralState
                "getPositionState" -> positionState
                else -> {
                    calls += method.name
                    null
                }
            }
        } as T
}

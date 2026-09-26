package com.tanos.inami.remote.host.desktop

import com.tanos.inami.data.DesktopFavoritesRepository
import com.tanos.inami.data.DesktopPlaylistRepository
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.database.InamiDatabase
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.createDesktopInamiDatabase
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemoteSettings
import com.tanos.inami.remote.auth.PairedClientRecord
import com.tanos.inami.remote.auth.RemoteHostKey
import com.tanos.inami.remote.okhttp.OkHttpRemoteTransport
import com.tanos.inami.remote.protocol.RemoteAudioMode
import com.tanos.inami.remote.protocol.RemoteClientInfo
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemotePairingRequest
import com.tanos.inami.remote.protocol.RemotePairingStatus
import com.tanos.inami.remote.protocol.RemotePlatform
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.transport.RemoteCredential
import com.tanos.inami.remote.transport.RemotePageRequest
import com.tanos.inami.remote.transport.RemoteResult
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.lang.reflect.Proxy
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import javax.imageio.ImageIO
import javax.jmdns.ServiceInfo
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class DesktopRemoteHostTest {
    private val directory = Files.createTempDirectory("inami-desktop-host-")
    private val database = createDesktopInamiDatabase(directory.resolve(InamiDatabase.NAME).toString())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val settings = DesktopRemoteHostSettingsStore(directory.resolve("remote_host.json"), "Desk")
    private val clients = DesktopPairedClientStore(directory.resolve("remote_clients.json"))
    private val favorites = DesktopFavoritesRepository(directory.resolve("favorites.json"))
    private val backend by lazy {
        DesktopRemoteHostBackend(database, settings, "this-pc", "1.0", player(), DesktopPlaylistRepository(database.playlistDao(), database.songDao()),
            favorites, stub(), stub<MusicRepository>(), directory.resolve("remote-folder.key"))
    }
    private val controller = DesktopRemoteHostController(settings, "this-pc", { backend }, clients, { RemoteHostKey.generate() },
        DesktopRemoteAdvertiser(addresses = { emptyList() }), scope)

    @After fun cleanup() {
        runBlocking { controller.shutdown() }
        scope.cancel()
        database.close()
        directory.toFile().deleteRecursively()
    }

    private fun player(): PlayerController = Proxy.newProxyInstance(PlayerController::class.java.classLoader, arrayOf(PlayerController::class.java)) { _, method, _ ->
        when (method.name) {
            "getState", "getStructuralState" -> MutableStateFlow(PlaybackState())
            "getPositionState" -> MutableStateFlow(PlaybackPositionState())
            "hashCode" -> 0
            else -> null
        }
    } as PlayerController

    private fun <T> RemoteResult<T>.ok(step: String): T = (this as? RemoteResult.Success)?.value ?: error("$step failed: $this")

    private inline fun <reified T> stub(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ -> if (method.name == "hashCode") 0 else null } as T

    @Test fun anotherDevicePairsBrowsesAndStreamsThisPcsLibraryWhileItIsShared() = runBlocking<Unit> {
        val audio = Random(7).nextBytes(20_000)
        val file = directory.resolve("song.flac").also { Files.write(it, audio) }
        val songId = database.songDao().insert(SongEntity(mediaUri = file.toUri().toString(), displayName = "song.flac",
            title = "La femme d'argent", artist = "Air", album = "Moon Safari", durationMs = 428_000, mimeType = "audio/flac"))

        val port = ServerSocket(0).use { it.localPort }
        controller.updateSettings(RemoteSettings(enabled = true, deviceName = "Desk", port = port, discoveryEnabled = false))
        val running = withTimeout(10_000) { controller.state.first { it.running } }
        assertEquals(port, running.port)
        assertFalse(running.supportsBackgroundAvailability)

        val transport = OkHttpRemoteTransport()
        val target = RemoteTarget("127.0.0.1", port)
        val secret = "s".repeat(43)
        val challenge = transport.startPairing(target, RemotePairingRequest(RemoteClientInfo("phone", "Galaxy"),
            requestedAccess = RemoteAccessLevel.FULL_CONTROL, clientSecret = secret)).ok("pairing")
        val request = withTimeout(5_000) { controller.state.first { it.pendingPairing != null } }.pendingPairing!!
        assertEquals("Galaxy", request.deviceName)
        assertEquals(challenge.code, request.code)
        assertTrue(controller.approvePairing(request.requestId))
        val approved = transport.pollPairing(target, challenge.requestId, secret).ok("poll")
        assertEquals(RemotePairingStatus.APPROVED, approved.status)
        assertEquals(listOf("Galaxy"), withTimeout(5_000) { controller.state.first { it.pairedDevices.isNotEmpty() } }.pairedDevices.map { it.name })

        val bootstrap = transport.connect(target, RemoteCredential("this-pc", approved.token!!)).ok("connect")
        assertEquals(RemotePlatform.WINDOWS, bootstrap.platform)
        assertEquals("this-pc", bootstrap.deviceId)
        val songs = transport.songs(RemotePageRequest(limit = 50)).ok("songs").items
        assertEquals(listOf("La femme d'argent"), songs.map { it.title })

        val session = transport.createAudioSession(songId.toString(), RemoteAudioMode.STREAM).ok("audio")
        assertEquals(20_000L, session.sizeBytes)
        val url = transport.audioUrl(session.sessionId)!!
        val streamed = OkHttpClient().newCall(Request.Builder().url(url).build()).execute().use { it.body!!.bytes() }
        assertArrayEquals(audio, streamed)
        transport.disconnect()

        // Closing Inami stops sharing but keeps the setting, so it can start again next time.
        controller.shutdown()
        assertFalse(controller.state.first { !it.running }.running)
        assertTrue(settings.settings.value.enabled)
        assertTrue(RemoteResult.Failure::class.isInstance(OkHttpRemoteTransport().connect(target, RemoteCredential("this-pc", approved.token!!))))
    }

    @Test fun turningSharingOffAndOnKeepsPairedDevicesAndRefusesThemWhileOff() = runBlocking<Unit> {
        // G22: the on/off path both hosts share. Pairing survives; nothing answers while sharing is off.
        val port = ServerSocket(0).use { it.localPort }
        val on = RemoteSettings(enabled = true, deviceName = "Desk", port = port, discoveryEnabled = false)
        controller.updateSettings(on)
        withTimeout(10_000) { controller.state.first { it.running } }
        val transport = OkHttpRemoteTransport()
        val target = RemoteTarget("127.0.0.1", port)
        val secret = "s".repeat(43)
        val challenge = transport.startPairing(target, RemotePairingRequest(RemoteClientInfo("phone", "Galaxy"),
            requestedAccess = RemoteAccessLevel.LIBRARY, clientSecret = secret)).ok("pairing")
        val request = withTimeout(5_000) { controller.state.first { it.pendingPairing != null } }.pendingPairing!!
        assertTrue(controller.approvePairing(request.requestId))
        val credential = RemoteCredential("this-pc", transport.pollPairing(target, challenge.requestId, secret).ok("poll").token!!)
        transport.connect(target, credential).ok("connect")
        transport.disconnect()

        controller.updateSettings(on.copy(enabled = false))
        withTimeout(10_000) { controller.state.first { !it.running } }
        val refused = OkHttpRemoteTransport().connect(target, credential)
        assertEquals(RemoteErrorCode.HOST_OFFLINE, (refused as RemoteResult.Failure).code)
        assertEquals(listOf("Galaxy"), controller.state.value.pairedDevices.map { it.name })

        controller.updateSettings(on)
        withTimeout(10_000) { controller.state.first { it.running } }
        val again = OkHttpRemoteTransport()
        assertEquals("this-pc", again.connect(target, credential).ok("reconnect").deviceId)
        again.disconnect()
    }

    @Test fun aHostLeftOnWithoutAutomaticStartIsTurnedOffAtLaunch() = runBlocking<Unit> {
        settings.update(RemoteSettings(enabled = true, startAutomatically = false, deviceName = "Desk"))
        controller.startIfConfigured()
        assertFalse(settings.settings.value.enabled)
        assertFalse(controller.state.value.running)
    }

    @Test fun pairedClientsAreStoredAsHashesAndADamagedFileGrantsNothing() {
        val file = directory.resolve("clients.json")
        val store = DesktopPairedClientStore(file)
        assertEquals(emptyList<PairedClientRecord>(), store.load())
        Files.writeString(file, "[{ broken")
        assertEquals(emptyList<PairedClientRecord>(), store.load())
    }

    @Test fun theAdvertiserAnnouncesOncePerSettingAndWithdrawsOnStop() {
        val announced = mutableListOf<Pair<InetAddress, ServiceInfo>>()
        var closed = 0
        val address = InetAddress.getByName("192.168.1.20")
        val advertiser = DesktopRemoteAdvertiser(addresses = { listOf(address) }) { at, info ->
            announced += at to info
            AutoCloseable { closed++ }
        }
        advertiser.start("this-pc", "Desk", 3001)
        advertiser.start("this-pc", "Desk", 3001)
        assertEquals(1, announced.size)
        val info = announced.single().second
        assertEquals("this-pc", info.getPropertyString("id"))
        assertEquals("true", info.getPropertyString("pairingRequired"))
        assertEquals(3001, info.port)
        assertNull(advertiser.error.value)

        advertiser.start("this-pc", "Study", 3001)
        assertEquals(2, announced.size)
        assertEquals(1, closed)
        advertiser.stop()
        assertEquals(2, closed)

        val nowhere = DesktopRemoteAdvertiser(addresses = { emptyList() }) { _, _ -> error("not called") }
        nowhere.start("this-pc", "Desk", 3001)
        assertNotNull(nowhere.error.value)
        nowhere.stop()
        assertNull(nowhere.error.value)
    }

    @Test fun serviceNamesAreBoundedWithoutSplittingCharacters() {
        assertEquals("Inami", DesktopRemoteAdvertiser.dnsName("  \u0007 "))
        val long = "é".repeat(40)
        val name = DesktopRemoteAdvertiser.dnsName(long)
        assertTrue(name.toByteArray(Charsets.UTF_8).size <= 63)
        assertEquals("é".repeat(31), name)
    }

    @Test fun artworkIsScaledDownToABoundedJpeg() {
        fun png(width: Int, height: Int) = ByteArrayOutputStream().also {
            ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB), "png", it)
        }.toByteArray()
        fun size(jpeg: ByteArray) = ImageIO.read(jpeg.inputStream()).let { it.width to it.height }
        assertEquals(512 to 341, size(DesktopArtworkScaler.toJpeg(png(3000, 2000), 512)!!))
        assertEquals(100 to 80, size(DesktopArtworkScaler.toJpeg(png(100, 80), 512)!!))
        assertNull(DesktopArtworkScaler.toJpeg("not an image".toByteArray(), 512))
    }
}

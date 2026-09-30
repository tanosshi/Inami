package com.tanos.inami.remote.backend.playhere

import com.sun.net.httpserver.HttpServer
import com.tanos.inami.data.RemotePlaybackUnavailableException
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.SongSource
import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.backend.RemoteUris
import com.tanos.inami.remote.cache.RoomRemoteCacheStore
import com.tanos.inami.remote.cache.createTestRemoteCacheDatabase
import com.tanos.inami.remote.protocol.RemoteAudioMode
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.transport.FakeRemoteHost
import com.tanos.inami.remote.transport.FakeRemoteTransport
import com.tanos.inami.remote.transport.RemoteFixtureLibrary
import com.tanos.inami.remote.transport.RemoteFixtureLibrary.Companion.songId
import com.tanos.inami.remote.ui.RemoteErrorMessages
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RemoteAudioCacheTest {
    private val directory = Files.createTempDirectory("inami-audio-cache-")
    private val database = createTestRemoteCacheDatabase(directory.resolve("db"))
    private val dao = database.remoteDao()
    private val host = FakeRemoteHost(RemoteFixtureLibrary.generate(seed = 3, songCount = 6))
    private val transport = FakeRemoteTransport(host)
    private val capabilities = MutableStateFlow(RemoteCapabilities(streamAudio = true, saveAudio = true))
    private val context = RemoteBackendContext(host.device.id, transport, RoomRemoteCacheStore(dao), capabilities)
    private val audioDirectory = directory.resolve("remote-audio")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var now = 1_000L
    private var maxBytes = 10_000L
    private val cache = RemoteAudioCache(audioDirectory, dao, { maxBytes }, { now }, renameRetryDelaysMs = listOf(10))

    private val audio = ByteArray(1_000) { (it % 251).toByte() }
    @Volatile private var served = audio
    @Volatile private var stallAfter: Int? = null
    private val release = CountDownLatch(1)
    private val ranges = CopyOnWriteArrayList<String?>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = Executors.newCachedThreadPool()
        createContext("/api/v1/audio/sessions/") { exchange ->
            try {
                val range = exchange.requestHeaders.getFirst("Range")
                ranges += range
                val body = served
                val start = range?.removePrefix("bytes=")?.substringBefore('-')?.toInt() ?: 0
                exchange.responseHeaders.add("ETag", "\"r1\"")
                if (range != null) exchange.responseHeaders.add("Content-Range", "bytes $start-${body.size - 1}/${body.size}")
                exchange.sendResponseHeaders(if (range != null) 206 else 200, (body.size - start).toLong())
                val stop = stallAfter
                if (stop != null) {
                    exchange.responseBody.write(body, start, stop - start)
                    exchange.responseBody.flush()
                    release.await(10, TimeUnit.SECONDS)
                } else {
                    exchange.responseBody.write(body, start, body.size - start)
                }
            } catch (_: Exception) {
            } finally {
                exchange.close()
            }
        }
        start()
    }

    @After fun cleanup() {
        release.countDown()
        scope.cancel()
        server.stop(0)
        database.close()
        directory.toFile().deleteRecursively()
    }

    private suspend fun connect() {
        transport.connect(RemoteTarget("127.0.0.1", server.address.port), host.issueCredential())
    }

    private fun spec(index: Int) = MediaItemSpec("9", RemoteUris.song(host.device.id, songId(index)), "Song $index", "A",
        source = SongSource.REMOTE)

    private fun files() = if (Files.isDirectory(audioDirectory)) audioDirectory.listDirectoryEntries().map { it.name }.sorted() else emptyList()

    @Test fun aSavedCopyIsTheOriginalFileAndPlaysWhileTheDeviceIsAway() = runBlocking<Unit> {
        connect()
        val saved = cache.save(context, songId(1), "Galaxy")
        assertEquals(RemoteAudioMode.SAVE, host.audioSessions.single().mode)
        assertEquals("audio/flac", saved.mimeType)
        val file = files().single()
        assertTrue(RemoteAudioCache.isCacheFileName(file) && !file.endsWith(".part"))
        assertArrayEquals(audio, Files.readAllBytes(audioDirectory.resolve(file)))
        assertEquals(audioDirectory.resolve(file).toUri().toString(), saved.uri)

        host.online = false
        val played = SavedCopyProvider(context, cache).open(spec(1), songId(1))!!
        assertEquals(saved.uri, played.uri)
        assertEquals("9", played.id)
        assertNull(played.streamExpiresAtMillis)
        assertNull(SavedCopyProvider(context, cache).open(spec(2), songId(2)))
        assertNull(SavedCopyProvider(context, cache, enabled = { false }).open(spec(1), songId(1)))
    }

    @Test fun aCancelledSaveKeepsNothingPlayableAndTheNextSaveResumesIt() = runBlocking<Unit> {
        connect()
        stallAfter = 300
        val job = scope.launch { cache.save(context, songId(1), "Galaxy") }
        val part = audioDirectory.resolve(RemoteAudioCache.fileName(host.device.id, songId(1), "r1") + ".part")
        withTimeout(5_000) { while (!Files.exists(part) || Files.size(part) < 300) delay(10) }
        withTimeout(2_000) { job.cancelAndJoin() }
        assertNull(cache.find(host.device.id, songId(1)))
        assertEquals(300L, Files.size(part))

        stallAfter = null
        release.countDown()
        val saved = cache.save(context, songId(1), "Galaxy")
        assertEquals(listOf(null, "bytes=300-"), ranges.toList())
        assertArrayEquals(audio, Files.readAllBytes(audioDirectory.resolve(files().single())))
        assertEquals(saved, cache.find(host.device.id, songId(1)))
    }

    @Test fun theLeastRecentlyPlayedCopiesMakeRoomAndATooLargeSongStreamsInstead() = runBlocking<Unit> {
        connect()
        maxBytes = 2_500
        now = 1; cache.save(context, songId(1), "Galaxy")
        now = 2; cache.save(context, songId(2), "Galaxy")
        now = 3; assertNotNull(cache.find(host.device.id, songId(1)))
        now = 4; cache.save(context, songId(3), "Galaxy")
        assertNull(cache.find(host.device.id, songId(2)))
        assertNotNull(cache.find(host.device.id, songId(1)))
        assertNotNull(cache.find(host.device.id, songId(3)))
        assertEquals(2_000L, cache.usedBytes())
        assertEquals(2, files().size)

        maxBytes = 500
        val tooLarge = runCatching { cache.save(context, songId(4), "Galaxy") }.exceptionOrNull()
        assertEquals("This song is larger than the space for saved audio", tooLarge?.message)
        val resolver = RemotePlaybackSourceResolver(context, mapOf(
            PlaybackSource.SAVE_FROM_DEVICE to SaveFromDeviceProvider(context, cache, { "Galaxy" }),
            PlaybackSource.STREAM_FROM_DEVICE to StreamFromDeviceProvider(context, { "Galaxy" }, { now }),
        ), priority = { listOf(PlaybackSource.SAVE_FROM_DEVICE, PlaybackSource.STREAM_FROM_DEVICE) })
        val resolved = resolver.resolve(spec(4))
        assertTrue(resolved.uri.startsWith("http://127.0.0.1:${server.address.port}/api/v1/audio/sessions/"))
        assertEquals(PlaybackSource.STREAM_FROM_DEVICE, resolver.used.value["9"])
    }

    @Test fun saveFromDevicePlaysTheCopyItJustSaved() = runBlocking<Unit> {
        connect()
        val provider = SaveFromDeviceProvider(context, cache, { "Galaxy" })
        val first = provider.open(spec(1), songId(1))!!
        assertTrue(first.uri.startsWith("file:"))
        // Played again, the saved copy is used without another download.
        assertEquals(first.uri, provider.open(spec(1), songId(1))!!.uri)
        assertEquals(1, host.audioSessions.size)
    }

    @Test fun aShortOrForbiddenDownloadIsNeverKept() = runBlocking<Unit> {
        connect()
        served = audio.copyOf(900)
        val short = runCatching { cache.save(context, songId(1), "Galaxy") }.exceptionOrNull()
        assertTrue(short is RemotePlaybackUnavailableException)
        assertEquals("The saved copy was incomplete. Try again", short?.message)
        assertEquals(emptyList<String>(), files())
        assertNull(cache.find(host.device.id, songId(1)))

        capabilities.value = RemoteCapabilities(streamAudio = true, saveAudio = false)
        val forbidden = runCatching { cache.save(context, songId(1), "Galaxy") }.exceptionOrNull()
        assertEquals(RemoteErrorMessages.forCode(RemoteErrorCode.AUDIO_DOWNLOAD_FORBIDDEN, "Galaxy"), forbidden?.message)
        assertEquals(1, host.audioSessions.size)
    }

    @Test fun clearingRemovesOnlyItsOwnFiles() = runBlocking<Unit> {
        connect()
        cache.save(context, songId(1), "Galaxy")
        val mine = files().single()
        audioDirectory.resolve("notes.txt").toFile().writeText("keep me")
        val orphan = "ra-" + "0".repeat(32) + ".audio"
        Files.write(audioDirectory.resolve(orphan), byteArrayOf(1))

        cache.clear("another-device")
        assertNotNull(cache.find(host.device.id, songId(1)))
        cache.sweepUnknownFiles()
        assertEquals(listOf("notes.txt", mine).sorted(), files())

        cache.clear(host.device.id)
        assertNull(cache.find(host.device.id, songId(1)))
        assertEquals(listOf("notes.txt"), files())
        assertEquals(0L, cache.usedBytes())
    }
}

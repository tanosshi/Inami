package com.tanos.inami.remote.backend.playhere

import com.tanos.inami.data.PlaybackSourceResolver
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.RemotePlaybackUnavailableException
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.backend.RemoteUris
import com.tanos.inami.remote.cache.RemotePlayReportEntity
import com.tanos.inami.remote.cache.RoomRemoteCacheStore
import com.tanos.inami.remote.cache.createTestRemoteCacheDatabase
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.transport.FakeRemoteHost
import com.tanos.inami.remote.transport.FakeRemoteTransport
import com.tanos.inami.remote.transport.RemoteFixtureLibrary
import com.tanos.inami.remote.transport.RemoteFixtureLibrary.Companion.songId
import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class PlayHereTest {
    private val directory = Files.createTempDirectory("inami-play-here-")
    private val database = createTestRemoteCacheDatabase(directory)
    private val cache = RoomRemoteCacheStore(database.remoteDao())
    private val library = RemoteFixtureLibrary.generate(seed = 3, songCount = 20)
    private val host = FakeRemoteHost(library)
    private val transport = FakeRemoteTransport(host)
    private val capabilities = MutableStateFlow(RemoteCapabilities(libraryBrowsing = true, streamAudio = true))
    private val context = RemoteBackendContext(host.device.id, transport, cache, capabilities)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var now = 1_000_000L

    @After fun cleanup() {
        scope.cancel()
        database.close()
        directory.toFile().deleteRecursively()
    }

    private suspend fun connect() {
        transport.connect(RemoteTarget("192.168.1.9", 3001), host.issueCredential())
    }

    private fun remoteSpec(index: Int, id: String = index.toString()) = MediaItemSpec(
        id = id, uri = RemoteUris.song(host.device.id, songId(index)), title = "Song $index", artist = "A", source = SongSource.REMOTE,
    )

    private fun stream() = StreamFromDeviceProvider(context, { "Galaxy" }, { now })

    @Test fun aSongStreamsThroughASessionUrlThatNeverCarriesTheToken() = runBlocking<Unit> {
        connect()
        val resolver = RemotePlaybackSourceResolver(context, mapOf(PlaybackSource.STREAM_FROM_DEVICE to stream()))
        val resolved = resolver.resolve(remoteSpec(4, id = "44"))
        val session = host.audioSessions.single()
        assertEquals(songId(4), session.songId)
        assertEquals("http://192.168.1.9:3001/api/v1/audio/sessions/${session.sessionId}", resolved.uri)
        assertEquals("44", resolved.id)
        assertEquals(SongSource.REMOTE, resolved.source)
        assertEquals("audio/flac", resolved.mimeType)
        assertEquals(now + StreamFromDeviceProvider.STREAM_RENEW_AFTER_MS, resolved.streamExpiresAtMillis)
        assertTrue(resolved.httpHeaders.isEmpty())
        assertEquals(PlaybackSource.STREAM_FROM_DEVICE, resolver.used.value["44"])
    }

    @Test fun sourcesAreTriedInTheUsersOrderAndEveryFallbackIsAnnounced() = runBlocking<Unit> {
        connect()
        val tried = mutableListOf<PlaybackSource>()
        val noCopy = PlaybackSourceProvider { _, _ -> tried += PlaybackSource.THIS_DEVICE_COPY; null }
        val cacheFails = PlaybackSourceProvider { _, _ -> tried += PlaybackSource.SAVED_COPY; throw RemotePlaybackUnavailableException("Saved copy is damaged") }
        var fallback = true
        val resolver = RemotePlaybackSourceResolver(context,
            mapOf(PlaybackSource.THIS_DEVICE_COPY to noCopy, PlaybackSource.SAVED_COPY to cacheFails, PlaybackSource.STREAM_FROM_DEVICE to stream()),
            priority = { listOf(PlaybackSource.SAVED_COPY, PlaybackSource.THIS_DEVICE_COPY, PlaybackSource.STREAM_FROM_DEVICE) },
            fallback = { fallback })
        val notices = mutableListOf<PlaybackSourceNotice>()
        val watcher = scope.launchCollect(resolver, notices)
        resolver.resolve(remoteSpec(1))
        assertEquals(listOf(PlaybackSource.SAVED_COPY, PlaybackSource.THIS_DEVICE_COPY), tried)
        withTimeout(2_000) { while (notices.isEmpty()) delay(5) }
        assertEquals(PlaybackSourceNotice("1", PlaybackSource.STREAM_FROM_DEVICE, PlaybackSource.SAVED_COPY, "Saved copy is damaged"), notices.single())
        watcher.cancel()

        // With fallback off the chosen source's own error shows and nothing switches.
        fallback = false
        tried.clear()
        val failure = runCatching { resolver.resolve(remoteSpec(2)) }.exceptionOrNull()
        assertEquals("Saved copy is damaged", failure?.message)
        assertEquals(listOf(PlaybackSource.SAVED_COPY), tried)
        assertEquals(1, host.audioSessions.size)
    }

    @Test fun streamingThatTheDeviceDoesNotAllowSaysWhy() = runBlocking<Unit> {
        connect()
        capabilities.value = capabilities.value.copy(streamAudio = false)
        val resolver = RemotePlaybackSourceResolver(context, mapOf(PlaybackSource.STREAM_FROM_DEVICE to stream()))
        val failure = runCatching { resolver.resolve(remoteSpec(1)) }.exceptionOrNull()
        assertEquals("Galaxy doesn't share audio with this device", failure?.message)
        assertTrue(host.audioSessions.isEmpty())
        // Songs of another device, or plain files, are never resolved by this device's session.
        assertTrue(runCatching { resolver.resolve(remoteSpec(1).copy(uri = RemoteUris.song("other", songId(1)))) }.isFailure)
        assertTrue(runCatching { resolver.resolve(remoteSpec(1).copy(uri = "file:///C:/Music/a.mp3")) }.isFailure)
    }

    @Test fun playsAreReportedOnceAndWaitWhileTheDeviceIsAway() = runBlocking<Unit> {
        connect()
        cache.putSongs(host.device.id, library.songs.take(3))
        val cacheIds = library.songs.take(3).map { cache.dao.song(host.device.id, it.id)!!.cacheId }
        val state = MutableStateFlow(PlaybackState())
        val position = MutableStateFlow(PlaybackPositionState())
        val player = fakePlayer(state, position)
        val reporter = RemotePlayReporter(context, player, { true }, scope, { now }, retryIntervalMs = 50)
        suspend fun play(index: Int) {
            state.value = PlaybackState(currentSong = Song(cacheIds[index], "S", "A", "", 200_000, sourceUri = "x", source = SongSource.REMOTE),
                durationMs = 200_000)
            position.value = PlaybackPositionState(0)
            delay(30)
        }
        suspend fun at(ms: Long) { position.value = PlaybackPositionState(ms); delay(30) }

        play(0); at(50_000); at(101_000); at(150_000)
        withTimeout(2_000) { while (host.playReports.isEmpty()) delay(10) }
        assertEquals(listOf(true), host.playReports.map { it.completed })

        play(1); at(5_000)
        host.online = false
        play(2); at(1_000)
        delay(100)
        assertEquals(1, host.playReports.size)
        assertEquals(1, reporter.pendingReports().size)
        host.online = true
        connect()
        withTimeout(2_000) { while (host.playReports.size < 2) delay(10) }
        assertEquals(listOf(true, false), host.playReports.map { it.completed })
        assertEquals(library.songs[1].id, host.playReports[1].songId)
        // A local song never reaches the other device's history.
        state.value = PlaybackState(currentSong = Song(1, "Local", "A", "", 200_000, sourceUri = "file:///a.mp3"), durationMs = 200_000)
        delay(50)
        at(150_000)
        delay(100)
        assertEquals(2, host.playReports.size)
    }

    @Test fun playsQueuedInAnEarlierRunAreSentInOrderAndOnlyTheNewestAreKept() = runBlocking<Unit> {
        connect()
        host.online = false
        repeat(RemotePlayReporter.MAX_PENDING + 5) { i ->
            cache.dao.queuePlayReport(RemotePlayReportEntity(host.device.id, "event-" + i.toString().padStart(4, '0'), songId(1),
                startedAtMs = i.toLong(), playedMs = 1_000, completed = false), keep = RemotePlayReporter.MAX_PENDING)
        }
        val reporter = RemotePlayReporter(context, fakePlayer(MutableStateFlow(PlaybackState()), MutableStateFlow(PlaybackPositionState())),
            { true }, scope, { now }, retryIntervalMs = 50)
        val pending = reporter.pendingReports()
        assertEquals(RemotePlayReporter.MAX_PENDING, pending.size)
        assertEquals("event-0005", pending.first().eventId)

        host.online = true
        connect()
        withTimeout(5_000) { while (reporter.pendingReports().isNotEmpty()) delay(20) }
        assertEquals((5 until RemotePlayReporter.MAX_PENDING + 5).map { "event-" + it.toString().padStart(4, '0') },
            host.playReports.map { it.eventId })
    }

    @Test fun thePreviousSongsPositionNeverCountsForTheNextSong() = runBlocking<Unit> {
        connect()
        cache.putSongs(host.device.id, library.songs.take(2))
        val cacheIds = library.songs.take(2).map { cache.dao.song(host.device.id, it.id)!!.cacheId }
        val state = MutableStateFlow(PlaybackState())
        val position = MutableStateFlow(PlaybackPositionState())
        RemotePlayReporter(context, fakePlayer(state, position), { true }, scope, { now }, retryIntervalMs = 50)
        fun song(index: Int) = PlaybackState(currentSong = Song(cacheIds[index], "S", "A", "", 200_000, sourceUri = "x",
            source = SongSource.REMOTE), durationMs = 200_000)
        state.value = song(0); delay(30)
        position.value = PlaybackPositionState(150_000); delay(30)
        withTimeout(2_000) { while (host.playReports.isEmpty()) delay(10) }

        // The player announces the next song before it resets the position.
        state.value = song(1)
        delay(100)
        assertEquals(1, host.playReports.size)
        position.value = PlaybackPositionState(120_000)
        withTimeout(2_000) { while (host.playReports.size < 2) delay(10) }
        assertEquals(listOf(library.songs[0].id, library.songs[1].id), host.playReports.map { it.songId })
    }

    @Test fun playHereNeverSendsAPlayerCommandToTheOtherDevice() = runBlocking<Unit> {
        connect()
        val state = MutableStateFlow(PlaybackState())
        val calls = mutableListOf<String>()
        val local = fakePlayer(state, MutableStateFlow(PlaybackPositionState()), calls)
        val resolver = RemotePlaybackSourceResolver(context, mapOf(PlaybackSource.STREAM_FROM_DEVICE to stream()))
        val reporter = RemotePlayReporter(context, local, { true }, scope, { now })
        val player = PlayHerePlaybackController(local, com.tanos.inami.remote.backend.RemoteFavoritesRepository(context), resolver, reporter, scope)
        host.requestLog.clear()
        player.setQueue(listOf(remoteSpec(1), remoteSpec(2)), 0)
        player.play()
        player.pause()
        player.skipToNext()
        player.seekTo(10_000)
        assertEquals(listOf("setRemoteSourceResolver", "setQueue", "play", "pause", "skipToNext", "seekTo"), calls)
        assertTrue(host.requestLog.toString(), host.requestLog.none { it in PLAYER_COMMANDS })
        player.release()
        assertEquals("setRemoteSourceResolver", calls.last())
        assertFalse("release" in calls) // This device's player belongs to the app.
    }

    private fun CoroutineScope.launchCollect(resolver: RemotePlaybackSourceResolver, into: MutableList<PlaybackSourceNotice>) =
        launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { resolver.notices.collect { into += it } }

    private fun fakePlayer(
        state: MutableStateFlow<PlaybackState>,
        position: MutableStateFlow<PlaybackPositionState>,
        calls: MutableList<String> = mutableListOf(),
    ): PlayerController = Proxy.newProxyInstance(PlayerController::class.java.classLoader, arrayOf(PlayerController::class.java)) { _, method, _ ->
        when (method.name) {
            "getState", "getStructuralState" -> state
            "getPositionState" -> position
            "hashCode" -> 0
            "toString" -> "fake player"
            else -> { calls += method.name; if (method.name == "setRemoteSourceResolver") Unit else null }
        }
    } as PlayerController

    private companion object {
        val PLAYER_COMMANDS = setOf("play", "pause", "seek", "next", "previous", "playItem", "setQueue", "playerCommand")
    }
}

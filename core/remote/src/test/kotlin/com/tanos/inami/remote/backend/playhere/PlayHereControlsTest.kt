package com.tanos.inami.remote.backend.playhere

import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.RemotePlaybackUnavailableException
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.backend.RemoteUris
import com.tanos.inami.remote.cache.RoomRemoteCacheStore
import com.tanos.inami.remote.cache.createTestRemoteCacheDatabase
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.transport.FakeRemoteHost
import com.tanos.inami.remote.transport.FakeRemoteTransport
import com.tanos.inami.remote.transport.RemoteFixtureLibrary
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class PlayHereControlsTest {
    private val directory = Files.createTempDirectory("inami-play-here-controls-")
    private val database = createTestRemoteCacheDatabase(directory)
    private val host = FakeRemoteHost(RemoteFixtureLibrary.generate(seed = 3, songCount = 3))
    private val context = RemoteBackendContext("phone", FakeRemoteTransport(host), RoomRemoteCacheStore(database.remoteDao()),
        MutableStateFlow(RemoteCapabilities(streamAudio = true)))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After fun cleanup() {
        scope.cancel()
        database.close()
        directory.toFile().deleteRecursively()
    }

    private fun spec() = MediaItemSpec("9", RemoteUris.song("phone", "h1"), "Blue Monday", "New Order", source = SongSource.REMOTE)

    private val noCopy = PlaybackSourceProvider { _, _ -> null }
    private val stream = PlaybackSourceProvider { spec, _ -> spec.copy(uri = "http://phone/audio", mimeType = "audio/flac") }

    private fun track(title: String) = RemoteTrack(title, "https://example.invalid/$title", title, "New Order",
        durationMs = 449_000, backend = StreamSource.NEWPIPE)

    @Test fun aPickedSourceIsUsedAloneAndShowsItsOwnError() = runBlocking<Unit> {
        val resolver = RemotePlaybackSourceResolver(context, mapOf(
            PlaybackSource.THIS_DEVICE_COPY to noCopy, PlaybackSource.STREAM_FROM_DEVICE to stream))
        assertEquals("http://phone/audio", resolver.resolve(spec()).uri)
        assertEquals(PlaybackSource.STREAM_FROM_DEVICE, resolver.used.value["9"])

        resolver.playFrom("9", PlaybackSource.THIS_DEVICE_COPY)
        val refused = runCatching { resolver.resolve(spec()) }.exceptionOrNull()
        assertTrue(refused is RemotePlaybackUnavailableException)
        assertEquals("This device doesn't have its own copy of this song", refused?.message)

        resolver.playFrom("9", PlaybackSource.ONLINE)
        assertEquals("Online playback isn't available here", runCatching { resolver.resolve(spec()) }.exceptionOrNull()?.message)
        // Another song still follows the automatic order.
        assertEquals("http://phone/audio", resolver.resolve(spec().copy(id = "10")).uri)
    }

    @Test fun anUncertainOnlineMatchIsOfferedAndThePickedOnePlays() = runBlocking<Unit> {
        val live = track("Blue Monday (Live)")
        val online = object : PlaybackSourceProvider, OnlineCandidateSource {
            override suspend fun open(spec: MediaItemSpec, hostSongId: String): MediaItemSpec? =
                throw LowConfidenceMatchException(listOf(live to 0.7))
            override suspend fun openCandidate(spec: MediaItemSpec, track: RemoteTrack) =
                spec.copy(uri = "https://stream.invalid/${track.title}", source = SongSource.STREAM)
        }
        val resolver = RemotePlaybackSourceResolver(context, mapOf(PlaybackSource.ONLINE to online, PlaybackSource.STREAM_FROM_DEVICE to stream),
            priority = { listOf(PlaybackSource.ONLINE) })
        assertEquals("No reliable online match was found for this song", runCatching { resolver.resolve(spec()) }.exceptionOrNull()?.message)
        assertEquals(OnlineMatchChoice("9", "Blue Monday", "New Order", listOf(live)), resolver.onlineChoice.value)

        resolver.playCandidate("9", live)
        assertNull(resolver.onlineChoice.value)
        val played = resolver.resolve(spec())
        assertEquals("https://stream.invalid/Blue Monday (Live)", played.uri)
        assertEquals(SongSource.REMOTE, played.source)
        assertEquals(PlaybackSource.ONLINE, resolver.used.value["9"])
    }

    @Test fun thePlayerShowsWhereTheSongComesFromAndAnnouncesFallbacks() = runBlocking<Unit> {
        val state = MutableStateFlow(PlaybackState())
        val calls = CopyOnWriteArrayList<String>()
        val resolver = RemotePlaybackSourceResolver(context, mapOf(
            PlaybackSource.THIS_DEVICE_COPY to noCopy, PlaybackSource.STREAM_FROM_DEVICE to stream))
        val controls = PlayHereControls(context, fakePlayer(state, calls), resolver, null, { "Galaxy" }, scope)
        val messages = CopyOnWriteArrayList<String>()
        scope.launch { controls.messages.collect { messages += it } }
        delay(50)

        resolver.resolve(spec())
        withTimeout(2_000) { while (messages.isEmpty()) delay(10) }
        assertEquals("This device's copy unavailable · Streaming from Galaxy", messages.single())

        state.value = PlaybackState(currentSong = Song(9, "Blue Monday", "New Order", "", 449_000, sourceUri = "http://phone/audio",
            mimeType = "audio/flac", source = SongSource.REMOTE))
        val shown = withTimeout(2_000) { controls.current.first { it != null } }!!
        assertEquals("Streaming from Galaxy · FLAC", shown.label)
        // Nothing can be saved without saved copies or the device's permission.
        assertFalse(controls.canSave)
        assertFalse(PlaybackSource.SAVE_FROM_DEVICE in controls.sources)
        assertEquals(listOf(PlaybackSource.THIS_DEVICE_COPY, PlaybackSource.STREAM_FROM_DEVICE), controls.sources)

        controls.playFrom(PlaybackSource.THIS_DEVICE_COPY)
        assertEquals(listOf("reloadCurrentRemote"), calls.toList())
        assertEquals("This device doesn't have its own copy of this song", runCatching { resolver.resolve(spec()) }.exceptionOrNull()?.message)

        // A song of this device has no badge and no source to pick.
        state.value = PlaybackState(currentSong = Song(1, "Local", "A", "", 1_000, sourceUri = "file:///a.mp3"))
        assertNull(withTimeout(2_000) { controls.current.first { it == null } })
        controls.playFrom(PlaybackSource.STREAM_FROM_DEVICE)
        assertEquals(1, calls.size)
    }

    @Test fun formatsAreNamedPlainly() {
        assertEquals("FLAC", PlayHereControls.formatName("audio/flac"))
        assertEquals("MP3", PlayHereControls.formatName("audio/mpeg"))
        assertEquals("WAV", PlayHereControls.formatName("audio/x-wav"))
        assertEquals("AAC", PlayHereControls.formatName("audio/mp4"))
        assertNull(PlayHereControls.formatName("application/octet-stream"))
        assertNull(PlayHereControls.formatName(null))
    }

    private fun fakePlayer(state: MutableStateFlow<PlaybackState>, calls: MutableList<String>): PlayerController =
        Proxy.newProxyInstance(PlayerController::class.java.classLoader, arrayOf(PlayerController::class.java)) { _, method, _ ->
            when (method.name) {
                "getState", "getStructuralState" -> state
                "getPositionState" -> MutableStateFlow(PlaybackPositionState())
                "hashCode" -> 0
                "toString" -> "fake player"
                else -> { calls += method.name; null }
            }
        } as PlayerController
}

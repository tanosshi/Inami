package com.tanos.inami.remote.backend.player

import com.tanos.inami.data.PlayerController
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.backend.RemoteDomainMapper
import com.tanos.inami.remote.backend.RemoteUris
import com.tanos.inami.remote.cache.RoomRemoteCacheStore
import com.tanos.inami.remote.cache.createTestRemoteCacheDatabase
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemoteEventEnvelope
import com.tanos.inami.remote.protocol.RemoteEventTypes
import com.tanos.inami.remote.protocol.RemoteFavoriteDto
import com.tanos.inami.remote.protocol.RemotePlaybackSnapshot
import com.tanos.inami.remote.protocol.RemoteQueueSnapshot
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.transport.FakeRemoteHost
import com.tanos.inami.remote.transport.FakeRemoteTransport
import com.tanos.inami.remote.transport.RemoteFixtureLibrary
import com.tanos.inami.remote.transport.RemoteFixtureLibrary.Companion.songId
import com.tanos.inami.remote.transport.RemoteResult
import com.tanos.inami.remote.transport.RemoteTransport
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class RemotePlayerControllerTest {
    private val directory = Files.createTempDirectory("inami-remote-player-")
    private val database = createTestRemoteCacheDatabase(directory)
    private val cache = RoomRemoteCacheStore(database.remoteDao())
    private val host = FakeRemoteHost(RemoteFixtureLibrary.generate(seed = 3, songCount = 1_200))
    private val transport = FakeRemoteTransport(host)
    private val capabilities = MutableStateFlow(RemoteCapabilities())
    /** Events the tests deliver by hand, so the controller never refreshes behind their back. */
    private val events = MutableSharedFlow<RemoteEventEnvelope>()
    private val clock = AtomicLong(0)
    private val collectors = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val controllers = mutableListOf<RemotePlayerController>()

    @After
    fun cleanup() {
        controllers.forEach(RemotePlayerController::release)
        collectors.cancel()
        database.close()
        directory.toFile().deleteRecursively()
    }

    private fun <T> RemoteResult<T>.value(): T =
        (this as? RemoteResult.Success)?.value ?: throw AssertionError("Expected success but was $this")

    private suspend fun connect() {
        val bootstrap = transport.connect(RemoteTarget("192.168.1.82", 3001), host.issueCredential()).value()
        capabilities.value = bootstrap.capabilities
    }

    /** Connected controller whose initial load has been published. */
    private suspend fun connectedController(using: RemoteTransport = transport): RemotePlayerController {
        connect()
        return controller(transport.playback().value(), using).also {
            it.awaitCommands()
            it.awaitState { state -> state.queue.size == 10 }
            transport.calls.clear()
        }
    }

    private fun controller(initial: RemotePlaybackSnapshot?, using: RemoteTransport = transport) = RemotePlayerController(
        context = RemoteBackendContext(host.device.id, using, cache, capabilities),
        initialPlayback = initial,
        events = events,
        monotonicClockMs = { clock.get() },
    ).also { controllers += it }

    private suspend fun RemotePlayerController.awaitState(predicate: (PlaybackState) -> Boolean): PlaybackState =
        withTimeout(5_000) { state.first(predicate) }

    private fun errorsOf(player: RemotePlayerController): List<RemoteErrorCode> {
        val errors = Collections.synchronizedList(mutableListOf<RemoteErrorCode>())
        collectors.launch { player.errors.collect { errors += it.code } }
        return errors
    }

    private fun spec(index: Int) = MediaItemSpec(
        id = index.toString(),
        uri = RemoteUris.song(host.device.id, songId(index)),
        title = "",
        artist = "",
    )

    @Test
    fun quickAppendsUseTheLatestRevisionInsteadOfConflicting() = runBlocking<Unit> {
        val player = connectedController()
        val errors = errorsOf(player)
        player.enqueueResolved(spec(20))
        player.enqueueResolved(spec(21))
        player.playNext(spec(22))
        player.awaitCommands()
        player.awaitState { it.queue.size == 13 }
        assertTrue(errors.toString(), errors.isEmpty())
    }

    @Test
    fun oneFailingCommandDoesNotStopTheCommandsAfterIt() = runBlocking<Unit> {
        val broken = object : RemoteTransport by transport {
            override suspend fun pause(): RemoteResult<RemotePlaybackSnapshot> = throw IllegalStateException("broken reply")
        }
        val player = connectedController(broken)
        val errors = errorsOf(player)
        player.pause()
        player.play()
        player.awaitCommands()
        assertEquals(listOf(RemoteErrorCode.INTERNAL_ERROR), errors.toList())
        assertTrue("play" in transport.calls)
    }

    @Test
    fun aSlowHostRequestNeverHoldsUpTheSharedEventStream() = runBlocking<Unit> {
        val gate = CompletableDeferred<Unit>()
        var slow = false
        val slowQueue = object : RemoteTransport by transport {
            override suspend fun queue(): RemoteResult<RemoteQueueSnapshot> {
                if (slow) gate.await()
                return transport.queue()
            }
        }
        val player = connectedController(slowQueue)
        slow = true
        // The first event starts a queue refresh that waits on the host.
        events.emit(RemoteEventEnvelope(RemoteEventTypes.QUEUE_CHANGED, Long.MAX_VALUE))
        // Every later event (revocation, sync) must still be taken off the shared stream at once.
        withTimeout(2_000) {
            repeat(200) { events.emit(RemoteEventEnvelope(RemoteEventTypes.QUEUE_CHANGED, Long.MAX_VALUE)) }
        }
        gate.complete(Unit)
        player.awaitState { it.queue.size == 10 }
    }

    @Test
    fun remoteCommandsReachTheHostAndNeverALocalPlayer() = runBlocking<Unit> {
        val local = SpyPlayerController()
        val player = connectedController()

        player.play()
        player.seekTo(45_000)
        player.awaitCommands()

        assertEquals(listOf("play", "seek"), transport.calls)
        val hostState = transport.playback().value()
        assertTrue(hostState.playing)
        assertEquals(45_000L, hostState.positionMs)
        player.awaitState { it.isPlaying && it.queue.size == 10 }
        assertEquals(0, local.calls)
        val remoteCalls = transport.calls.toList()
        local.play()
        assertEquals(1, local.calls)
        assertEquals("Local Play must not send a Remote command", remoteCalls, transport.calls)
    }

    @Test
    fun staleQueueMoveRefreshesInsteadOfApplying() = runBlocking<Unit> {
        val player = connectedController()
        val errors = errorsOf(player)
        // Another controller edits the queue; this one has not received the event yet.
        transport.addToQueue(listOf(songId(50)), transport.queue().value().revision).value()
        transport.calls.clear()

        player.moveQueueItem(0, 3)
        player.awaitCommands()

        assertEquals(listOf("moveQueueItem", "playback", "queue"), transport.calls)
        assertEquals(listOf(RemoteErrorCode.CONFLICT), errors.toList())
        val hostQueue = transport.queue().value()
        assertEquals(songId(0), hostQueue.items.first().songId)
        assertEquals(11, hostQueue.items.size)
        player.awaitState { it.queue.size == 11 }
    }

    @Test
    fun queuedMoveTargetsTheItemTheUserSawEvenAfterALiveQueueUpdate() = runBlocking<Unit> {
        val requested = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val gated = object : RemoteTransport by transport {
            override suspend fun play(): RemoteResult<RemotePlaybackSnapshot> {
                requested.complete(Unit)
                release.await()
                return transport.play()
            }
        }
        val player = connectedController(gated)
        val errors = errorsOf(player)

        player.play()
        requested.await()
        // Issued while "play" waits: refers to the first item as shown now.
        player.moveQueueItem(0, 3)

        // The host drops that item and the controller hears about it before the move runs.
        val before = transport.queue().value()
        val removed = transport.removeFromQueue(listOf(before.items[0].itemId), before.revision).value()
        events.emit(RemoteEventEnvelope(RemoteEventTypes.QUEUE_CHANGED, removed.revision))
        player.awaitState { it.queue.size == 9 }

        release.complete(Unit)
        player.awaitCommands()

        assertEquals(listOf(RemoteErrorCode.CONFLICT), errors.toList())
        // The move was not re-targeted at whatever item moved into position 0.
        assertEquals(before.items.drop(1).map { it.itemId }, transport.queue().value().items.map { it.itemId })
    }

    @Test
    fun positionInterpolatesBetweenUpdatesSnapsOnSeekAndFreezesWhenLost() = runBlocking<Unit> {
        connect()
        transport.play().value()
        val player = controller(transport.playback().value())
        player.awaitCommands()

        assertEquals(0L, player.estimatePositionMs())
        clock.set(400)
        assertEquals(400L, player.estimatePositionMs())

        // A host position update (2-4 Hz) snaps the estimate, which then advances locally.
        val snapshot = transport.playback().value()
        events.emit(RemoteEventEnvelope(RemoteEventTypes.PLAYBACK_POSITION, snapshot.revision, buildJsonObject {
            put("positionMs", 1_000)
            put("durationMs", snapshot.durationMs)
            put("playing", true)
            put("buffering", false)
        }))
        withTimeout(2_000) { while (player.estimatePositionMs() != 1_000L) delay(5) }
        clock.set(650)
        assertEquals(1_250L, player.estimatePositionMs())

        player.seekTo(30_000)
        player.awaitCommands()
        assertEquals(30_000L, player.estimatePositionMs())
        clock.set(750)
        assertEquals(30_100L, player.estimatePositionMs())

        // Connection lost: the position freezes instead of running on.
        host.online = false
        assertEquals(30_100L, player.estimatePositionMs())
        clock.set(5_000)
        assertEquals(30_100L, player.estimatePositionMs())
    }

    @Test
    fun aResponseArrivingAfterTheConnectionWasLostIsIgnored() = runBlocking<Unit> {
        val requested = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val delayed = object : RemoteTransport by transport {
            override suspend fun seek(positionMs: Long): RemoteResult<RemotePlaybackSnapshot> {
                val response = transport.seek(positionMs)
                requested.complete(Unit)
                release.await()
                return response
            }
        }
        connect()
        transport.play().value()
        val player = controller(transport.playback().value(), delayed)
        player.awaitCommands()
        clock.set(100)

        player.seekTo(30_000)
        requested.await()
        host.online = false
        assertEquals(100L, player.estimatePositionMs())

        release.complete(Unit)
        player.awaitCommands()
        clock.set(5_000)
        // The late success neither applied the seek nor restarted the clock.
        assertEquals(100L, player.estimatePositionMs())
    }

    @Test
    fun aRestartedHostCountingFromLowerRevisionsIsFollowedAfterReconnect() = runBlocking<Unit> {
        val player = connectedController()
        host.playbackRevision = 1_000
        player.play()
        player.awaitCommands()
        player.awaitState { it.isPlaying }

        // The host restarts (for example after its clock moved back) and counts from a lower revision.
        host.online = false
        host.playbackRevision = 5
        host.pause()
        host.online = true
        connect()
        player.awaitState { !it.isPlaying }
    }

    @Test
    fun commandsAreNotSentWhileReconnectingAndLocalFeaturesDoNothing() = runBlocking<Unit> {
        val player = connectedController()
        val errors = errorsOf(player)

        player.reResolveCurrentStream()
        player.setPendingStreamQueue(listOf(spec(1)), 0)
        player.setRadioSeed(spec(1))
        player.awaitCommands()
        assertTrue(transport.calls.isEmpty())
        assertEquals(listOf(RemoteErrorCode.INVALID_REQUEST), errors.toList())

        host.online = false
        transport.calls.clear()
        player.play()
        player.skipToNext()
        player.moveQueueItem(0, 1)
        player.awaitCommands()

        assertTrue(transport.calls.isEmpty())
        assertEquals(List(3) { RemoteErrorCode.HOST_OFFLINE }, errors.drop(1))
    }

    @Test
    fun playbackOnlySongsHaveStableIdsAndPickUpCacheAndFavouritesLive() = runBlocking<Unit> {
        // No library sync: the device may play but has not cached any songs.
        val player = connectedController()
        val hostCurrent = host.song(songId(0))!!
        val current = player.state.value.currentSong!!
        assertTrue(current.id < 0)
        assertEquals(hostCurrent.title, current.title)
        assertEquals(songId(0), player.hostSongId(current.id))
        assertEquals(current.id, RemotePlayerController.stableId(songId(0)))
        assertEquals(RemoteDomainMapper.UNKNOWN_TITLE, player.state.value.queue[1].title)

        // Sync arrives later, including an outdated row for the current song: no playback event needed.
        cache.putSongs(host.device.id, (0 until 10).map { host.song(songId(it))!! }.map {
            if (it.id == songId(0)) it.copy(title = "Outdated cached title") else it
        })
        val synced = player.awaitState { it.queue[1].title == host.song(songId(1))!!.title }
        assertEquals(hostCurrent.title, synced.currentSong!!.title)
        assertTrue(synced.currentSong!!.id > 0)

        cache.putFavorites(host.device.id, listOf(RemoteFavoriteDto("song", songId(1), favorite = true)))
        val favourite = player.awaitState { it.queue[1].id in it.favoriteSongIds }
        assertNotNull(favourite.queue[1])
    }

    @Test
    fun olderHostNeverReceivesStagingFieldsOrPartialLargeQueues() = runBlocking<Unit> {
        val player = connectedController()
        capabilities.value = capabilities.value.copy(stagedQueue = false)
        val errors = errorsOf(player)
        player.setQueue(List(1200, ::spec), 700)
        player.awaitCommands()
        assertEquals(listOf(RemoteErrorCode.ITEM_UNAVAILABLE), errors.toList())
        assertTrue(transport.calls.isEmpty())
        assertEquals(10, transport.queue().value().items.size)
    }

    @Test
    fun clientPublishesActualHostOccurrenceOrder() = runBlocking<Unit> {
        val ordered = object : RemoteTransport by transport {
            override suspend fun queue(): RemoteResult<com.tanos.inami.remote.protocol.RemoteQueueSnapshot> {
                val snapshot = transport.queue().value()
                return RemoteResult.Success(snapshot.copy(playOrder = snapshot.items.indices.reversed().toList()))
            }
        }
        val player = connectedController(ordered)
        val state = player.awaitState { it.playOrder.isNotEmpty() }
        assertEquals((9 downTo 0).toList(), state.playOrder)
    }

    @Test
    fun largeQueuesKeepTheirOrderAndStartSongInBoundedBatches() = runBlocking<Unit> {
        val player = connectedController()
        val specs = List(1_200, ::spec)

        player.setQueue(specs, startIndex = 0)
        player.awaitCommands()
        assertEquals(3, transport.calls.count { it == "playItem" })
        assertEquals(0, transport.calls.count { it == "addToQueue" })
        assertEquals(List(1_200) { songId(it) }, transport.queue().value().items.map { it.songId })

        // Staging past the first batch never starts or pauses an intermediate queue.
        transport.calls.clear()
        player.setQueue(specs, startIndex = 700)
        player.awaitCommands()
        // Only the controller's host mutations, captured before the verification reads below.
        val mutations = transport.calls.filter { it in setOf("playItem", "pause", "addToQueue") }
        assertEquals(listOf("playItem", "playItem", "playItem"), mutations)
        assertEquals(List(1_200) { songId(it) }, transport.queue().value().items.map { it.songId })
        val playing = transport.playback().value()
        assertEquals(songId(700), playing.currentMediaId)
        assertTrue(playing.playing)

        // Oversized lists and songs from local files or other devices are refused, never truncated or sent.
        val errors = errorsOf(player)
        transport.calls.clear()
        player.setQueue(List(RemotePlayerController.MAX_QUEUE_SONGS + 1) { spec(it % 1_200) }, 0)
        player.setQueue(listOf(MediaItemSpec("1", "content://media/external/audio/1", "", "")), 0)
        player.playNext(MediaItemSpec("2", RemoteUris.song("another-device", songId(2)), "", ""))
        player.awaitCommands()
        assertTrue(transport.calls.isEmpty())
        assertEquals(List(3) { RemoteErrorCode.INVALID_REQUEST }, errors.toList())
    }

    /** Stand-in for the local player: any call would mean Remote commands leaked into local playback. */
    private class SpyPlayerController : PlayerController {
        var calls = 0
        override val state: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState())
        override fun setQueue(items: List<MediaItemSpec>, startIndex: Int) { calls++ }
        override fun playNext(spec: MediaItemSpec) { calls++ }
        override fun setPendingStreamQueue(
            items: List<MediaItemSpec>,
            startIndex: Int,
            suggestionPlaylist: com.tanos.inami.model.SuggestionPlaylist?,
        ) { calls++ }
        override fun play() { calls++ }
        override fun pause() { calls++ }
        override fun seekTo(positionMs: Long) { calls++ }
        override fun seekToIndex(index: Int) { calls++ }
        override fun moveQueueItem(from: Int, to: Int) { calls++ }
        override fun removeQueueItem(index: Int) { calls++ }
        override fun skipToNext() { calls++ }
        override fun skipToPrevious() { calls++ }
        override fun setRepeatMode(mode: RepeatMode) { calls++ }
        override fun setShuffleEnabled(enabled: Boolean) { calls++ }
        override fun setFavorite(mediaId: Long, favorite: Boolean) { calls++ }
        override fun enqueueResolved(spec: MediaItemSpec) { calls++ }
        override fun reResolveCurrentStream() { calls++ }
        override fun replaceCurrentIfStream(mediaId: String, spec: MediaItemSpec) { calls++ }
        override fun release() { calls++ }
    }
}

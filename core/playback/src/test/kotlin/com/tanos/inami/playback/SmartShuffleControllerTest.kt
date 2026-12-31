package com.tanos.inami.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.test.core.app.ApplicationProvider
import com.tanos.inami.data.SmartShuffleFallbackRequest
import com.tanos.inami.data.SmartShuffleFallbackResult
import com.tanos.inami.data.SmartShufflePlan
import com.tanos.inami.data.SmartShufflePlanRequest
import com.tanos.inami.data.SmartShuffleRepository
import com.tanos.inami.data.SmartShuffleTransitionEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SmartShuffleControllerTest {
    @Test(timeout = 20_000L)
    fun `applies explicit order while preserving current item`() = runTest {
        val player = SwitchablePlayer(TestExoPlayerBuilder(ApplicationProvider.getApplicationContext()).build())
        val repository = RecordingSmartShuffleRepository()
        val controller = SmartShuffleController(
            player = player,
            repository = repository,
            scope = this,
            defaultDispatcher = StandardTestDispatcher(testScheduler),
            nextSeed = { 71L },
        )
        try {
            player.setMediaItems(mediaItems(4), 2, 0L)
            controller.start()
            controller.setEnabled(true)
            player.shuffleModeEnabled = true

            advanceUntilIdle()

            assertEquals(2, player.currentMediaItemIndex)
            assertEquals(0, player.nextMediaItemIndex)
            assertEquals(1, repository.requests.size)
            assertEquals(2, repository.requests.single().currentQueueIndex)
        } finally {
            controller.release()
            player.release()
        }
    }

    @Test(timeout = 20_000L)
    fun `online pick joining the queue slots behind its anchor without replanning`() = runTest {
        val player = SwitchablePlayer(TestExoPlayerBuilder(ApplicationProvider.getApplicationContext()).build())
        val repository = RecordingSmartShuffleRepository()
        val schedule = OnlinePickSchedule().apply { schedule("99", "1") }
        val controller = SmartShuffleController(
            player = player,
            repository = repository,
            scope = this,
            defaultDispatcher = StandardTestDispatcher(testScheduler),
            nextSeed = { 19L },
            pickSchedule = schedule,
        )
        try {
            player.setMediaItems(mediaItems(4), 0, 0L)
            controller.start()
            controller.setEnabled(true)
            player.shuffleModeEnabled = true
            advanceUntilIdle()
            assertEquals(1, repository.requests.size)

            player.addMediaItem(mediaItem("99"))
            advanceUntilIdle()

            assertEquals(1, repository.requests.size)
            assertEquals(listOf(0, 1, 4, 2, 3), traversal(player))
        } finally {
            controller.release()
            player.release()
        }
    }

    @Test(timeout = 20_000L)
    fun `queue removal keeps the plan and drops only the removed entry`() = runTest {
        val player = SwitchablePlayer(TestExoPlayerBuilder(ApplicationProvider.getApplicationContext()).build())
        val repository = RecordingSmartShuffleRepository()
        val controller = SmartShuffleController(
            player = player,
            repository = repository,
            scope = this,
            defaultDispatcher = StandardTestDispatcher(testScheduler),
            nextSeed = { 19L },
        )
        try {
            player.setMediaItems(mediaItems(4), 0, 0L)
            controller.start()
            controller.setEnabled(true)
            player.shuffleModeEnabled = true
            advanceUntilIdle()

            player.removeMediaItem(2)
            advanceUntilIdle()

            assertEquals(1, repository.requests.size)
            assertEquals(listOf(0, 1, 2), traversal(player))
        } finally {
            controller.release()
            player.release()
        }
    }

    @Test(timeout = 20_000L)
    fun `a planned queue never replans while it plays`() = runTest {
        val player = SwitchablePlayer(TestExoPlayerBuilder(ApplicationProvider.getApplicationContext()).build())
        val repository = RecordingSmartShuffleRepository()
        val controller = SmartShuffleController(
            player = player,
            repository = repository,
            scope = this,
            defaultDispatcher = StandardTestDispatcher(testScheduler),
            nextSeed = { 23L },
        )
        try {
            player.setMediaItems(mediaItems(6), 0, 0L)
            controller.start()
            controller.setEnabled(true)
            player.shuffleModeEnabled = true
            advanceUntilIdle()

            repeat(4) {
                player.seekToNextMediaItem()
                advanceUntilIdle()
            }

            assertEquals(1, repository.requests.size)
            assertEquals(listOf(0, 1, 2, 3, 4, 5), traversal(player))
        } finally {
            controller.release()
            player.release()
        }
    }

    @Test(timeout = 20_000L)
    fun `turning smart shuffle back on plans for the song playing now`() = runTest {
        val player = SwitchablePlayer(TestExoPlayerBuilder(ApplicationProvider.getApplicationContext()).build())
        val repository = RecordingSmartShuffleRepository()
        var seed = 5L
        val controller = SmartShuffleController(
            player = player,
            repository = repository,
            scope = this,
            defaultDispatcher = StandardTestDispatcher(testScheduler),
            nextSeed = { seed++ },
        )
        try {
            player.setMediaItems(mediaItems(6), 0, 0L)
            controller.start()
            controller.setEnabled(true)
            player.shuffleModeEnabled = true
            advanceUntilIdle()
            player.seekToNextMediaItem()
            advanceUntilIdle()
            val first = repository.requests.single()

            controller.setEnabled(false)
            advanceUntilIdle()
            controller.setEnabled(true)
            advanceUntilIdle()

            val replanned = repository.requests.last()
            assertEquals(2, repository.requests.size)
            assertEquals(1, player.currentMediaItemIndex)
            assertEquals(player.currentMediaItemIndex, replanned.currentQueueIndex)
            assertEquals(emptyList<Int>(), replanned.playedQueueIndices)
            org.junit.Assert.assertNotEquals(first.seed, replanned.seed)
        } finally {
            controller.release()
            player.release()
        }
    }

    @Test(timeout = 20_000L)
    fun `starting another song from the same list plans around that song`() = runTest {
        val player = SwitchablePlayer(TestExoPlayerBuilder(ApplicationProvider.getApplicationContext()).build())
        val repository = RecordingSmartShuffleRepository()
        var seed = 40L
        val controller = SmartShuffleController(
            player = player,
            repository = repository,
            scope = this,
            defaultDispatcher = StandardTestDispatcher(testScheduler),
            nextSeed = { seed++ },
        )
        try {
            player.setMediaItems(mediaItems(8), 0, 0L)
            controller.start()
            controller.setEnabled(true)
            player.shuffleModeEnabled = true
            advanceUntilIdle()

            player.setMediaItems(mediaItems(8), 5, 0L)
            advanceUntilIdle()

            assertEquals(2, repository.requests.size)
            assertEquals(5, repository.requests.last().currentQueueIndex)
            assertEquals(emptyList<Int>(), repository.requests.last().playedQueueIndices)
            assertEquals(listOf(5, 0, 1, 2, 3, 4, 6, 7), traversal(player))
        } finally {
            controller.release()
            player.release()
        }
    }

    @Test(timeout = 20_000L)
    fun `picking a far song from the queue replans while next and previous keep the plan`() = runTest {
        val player = SwitchablePlayer(TestExoPlayerBuilder(ApplicationProvider.getApplicationContext()).build())
        val repository = RecordingSmartShuffleRepository()
        val controller = SmartShuffleController(
            player = player,
            repository = repository,
            scope = this,
            defaultDispatcher = StandardTestDispatcher(testScheduler),
            nextSeed = { 7L },
        )
        try {
            player.setMediaItems(mediaItems(8), 0, 0L)
            controller.start()
            controller.setEnabled(true)
            player.shuffleModeEnabled = true
            advanceUntilIdle()
            player.seekToNextMediaItem()
            advanceUntilIdle()
            player.seekToPreviousMediaItem()
            advanceUntilIdle()
            assertEquals(1, repository.requests.size)

            player.seekTo(6, 0L)
            advanceUntilIdle()

            assertEquals(2, repository.requests.size)
            assertEquals(6, repository.requests.last().currentQueueIndex)
            assertEquals(listOf(6, 0, 1, 2, 3, 4, 5, 7), traversal(player))
        } finally {
            controller.release()
            player.release()
        }
    }

    @Test(timeout = 20_000L)
    fun `play next follows the current song in ordinary shuffle too`() = runTest {
        val player = SwitchablePlayer(TestExoPlayerBuilder(ApplicationProvider.getApplicationContext()).build())
        val controller = SmartShuffleController(
            player = player,
            repository = RecordingSmartShuffleRepository(),
            scope = this,
            defaultDispatcher = StandardTestDispatcher(testScheduler),
            nextSeed = { 7L },
        )
        try {
            player.setMediaItems(mediaItems(20), 4, 0L)
            controller.start()
            player.shuffleModeEnabled = true
            advanceUntilIdle()

            // The player's own order is random, so once isn't enough.
            repeat(30) { round ->
                player.addMediaItem(player.currentMediaItemIndex + 1, mediaItem("chosen$round"))
                advanceUntilIdle()
                assertEquals("chosen$round", player.getMediaItemAt(player.nextMediaItemIndex).mediaId)
                player.seekToNextMediaItem()
                advanceUntilIdle()
            }
        } finally {
            controller.release()
            player.release()
        }
    }

    private fun traversal(player: Player): List<Int> {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return emptyList()
        val order = mutableListOf<Int>()
        var index = timeline.getFirstWindowIndex(true)
        while (index != C.INDEX_UNSET && order.size < timeline.windowCount) {
            order += index
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
        }
        return order
    }

    private fun mediaItems(size: Int): List<MediaItem> =
        List(size) { mediaItem(it.toString()) }

    private fun mediaItem(id: String): MediaItem =
        MediaItem.Builder().setMediaId(id).setUri("file:///music/$id.mp3").build()
}

private class RecordingSmartShuffleRepository(
    private val prefixLength: Int? = null,
) : SmartShuffleRepository {
    val requests = mutableListOf<SmartShufflePlanRequest>()
    val orders = mutableListOf<List<Int>>()

    override suspend fun createPlan(request: SmartShufflePlanRequest): SmartShufflePlan {
        requests += request
        val tail = request.queue.indices.filter { it != request.currentQueueIndex }
        val order = intArrayOf(request.currentQueueIndex, *tail.toIntArray())
        orders += order.toList()
        return SmartShufflePlan(
            orderedQueueIndices = order,
            smartPrefixLength = prefixLength ?: tail.size,
            randomSeed = request.seed,
            reasonsByQueueIndex = emptyMap(),
            generatedAtEpochMs = 0L,
            queueGeneration = request.queueGeneration,
            stableQueueId = request.stableQueueId,
        )
    }

    override suspend fun selectLocalFallback(
        request: SmartShuffleFallbackRequest,
    ): SmartShuffleFallbackResult = SmartShuffleFallbackResult.NoPlayableLocalSong

    override suspend fun recordTransition(event: SmartShuffleTransitionEvent) = Unit
}

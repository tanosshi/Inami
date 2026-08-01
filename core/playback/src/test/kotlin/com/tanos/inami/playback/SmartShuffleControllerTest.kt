package com.tanos.inami.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.test.core.app.ApplicationProvider
import com.tanos.inami.data.SmartShuffleExtendRequest
import com.tanos.inami.data.SmartShuffleFallbackRequest
import com.tanos.inami.data.SmartShuffleFallbackResult
import com.tanos.inami.data.SmartShufflePlan
import com.tanos.inami.data.SmartShufflePlanExtension
import com.tanos.inami.data.SmartShufflePlanRequest
import com.tanos.inami.data.SmartShuffleRepository
import com.tanos.inami.data.SmartShuffleTransitionEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        val player = TestExoPlayerBuilder(ApplicationProvider.getApplicationContext()).build()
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
    fun `queue insertion replans with new generation and full permutation`() = runTest {
        val player = TestExoPlayerBuilder(ApplicationProvider.getApplicationContext()).build()
        val repository = RecordingSmartShuffleRepository()
        val controller = SmartShuffleController(
            player = player,
            repository = repository,
            scope = this,
            defaultDispatcher = StandardTestDispatcher(testScheduler),
            nextSeed = { 19L },
        )
        try {
            player.setMediaItems(mediaItems(3), 0, 0L)
            controller.start()
            controller.setEnabled(true)
            player.shuffleModeEnabled = true
            advanceUntilIdle()

            player.addMediaItem(1, mediaItem("99"))
            advanceUntilIdle()

            assertEquals(2, repository.requests.size)
            val first = repository.requests.first()
            val second = repository.requests.last()
            assertTrue(second.queueGeneration > first.queueGeneration)
            assertEquals(4, second.queue.size)
            assertEquals(listOf(0, 1, 2, 3), repository.orders.last().sorted())
        } finally {
            controller.release()
            player.release()
        }
    }

    private fun mediaItems(size: Int): List<MediaItem> =
        List(size) { mediaItem(it.toString()) }

    private fun mediaItem(id: String): MediaItem =
        MediaItem.Builder().setMediaId(id).setUri("file:///music/$id.mp3").build()
}

private class RecordingSmartShuffleRepository : SmartShuffleRepository {
    val requests = mutableListOf<SmartShufflePlanRequest>()
    val orders = mutableListOf<List<Int>>()

    override suspend fun createPlan(request: SmartShufflePlanRequest): SmartShufflePlan {
        requests += request
        val tail = request.queue.indices.filter { it != request.currentQueueIndex }
        val order = intArrayOf(request.currentQueueIndex, *tail.toIntArray())
        orders += order.toList()
        return SmartShufflePlan(
            orderedQueueIndices = order,
            smartPrefixLength = tail.size,
            randomSeed = request.seed,
            reasonsByQueueIndex = emptyMap(),
            generatedAtEpochMs = 0L,
            queueGeneration = request.queueGeneration,
            stableQueueId = request.stableQueueId,
        )
    }

    override suspend fun extendPlan(request: SmartShuffleExtendRequest): SmartShufflePlanExtension {
        val plan = createPlan(request.request)
        return SmartShufflePlanExtension(
            orderedQueueIndices = plan.orderedQueueIndices,
            smartPrefixLength = plan.smartPrefixLength,
            reasonsByQueueIndex = plan.reasonsByQueueIndex,
            generatedAtEpochMs = plan.generatedAtEpochMs,
            queueGeneration = plan.queueGeneration,
            stableQueueId = plan.stableQueueId,
        )
    }

    override suspend fun selectLocalFallback(
        request: SmartShuffleFallbackRequest,
    ): SmartShuffleFallbackResult = SmartShuffleFallbackResult.NoPlayableLocalSong

    override suspend fun recordTransition(event: SmartShuffleTransitionEvent) = Unit
}

package com.tanos.inami.data.metadata

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MusicBrainzRateLimiterTest {

    @Test
    fun `first slot is granted immediately`() = runTest {
        val limiter = MusicBrainzRateLimiter(minIntervalMs = 1_000L, nowMs = { currentTime })
        limiter.awaitSlot()
        assertTrue("expected no delay on first slot", currentTime == 0L)
    }

    @Test
    fun `consecutive slots are spaced by at least the interval`() = runTest {
        val limiter = MusicBrainzRateLimiter(minIntervalMs = 1_000L, nowMs = { currentTime })

        limiter.awaitSlot()
        val afterFirst = currentTime
        limiter.awaitSlot()
        val afterSecond = currentTime
        limiter.awaitSlot()
        val afterThird = currentTime

        assertTrue(afterSecond - afterFirst >= 1_000L)
        assertTrue(afterThird - afterSecond >= 1_000L)
    }

    @Test
    fun `concurrent callers are serialized and spaced`() = runTest {
        val limiter = MusicBrainzRateLimiter(minIntervalMs = 1_000L, nowMs = { currentTime })
        val grants = mutableListOf<Long>()

        val jobs = List(4) {
            launch {
                limiter.awaitSlot()
                grants += currentTime
            }
        }
        jobs.forEach { it.join() }

        grants.sort()
        for (i in 1 until grants.size) {
            assertTrue(
                "grant $i too close to previous: ${grants[i]} vs ${grants[i - 1]}",
                grants[i] - grants[i - 1] >= 1_000L,
            )
        }
    }
}

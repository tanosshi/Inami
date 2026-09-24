package com.tanos.inami.remote.session

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconnectBackoffTest {
    @Test
    fun growsExponentiallyUntilTheCap() {
        val backoff = ReconnectBackoff(initialDelayMs = 1_000, maxDelayMs = 30_000, jitterRatio = 0.0)
        val delays = List(7) { backoff.nextDelayMs() }
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L), delays)
        assertEquals(7, backoff.attempt)
    }

    @Test
    fun neverOverflowsOrExceedsTheCapAfterManyAttempts() {
        val backoff = ReconnectBackoff(initialDelayMs = 1_000, maxDelayMs = 30_000, random = Random(42))
        repeat(500) {
            val delay = backoff.nextDelayMs()
            assertTrue("delay $delay out of range", delay in 1L..30_000L)
        }
    }

    @Test
    fun jitterStaysWithinTheConfiguredRatio() {
        val low = ReconnectBackoff(initialDelayMs = 8_000, maxDelayMs = 60_000, jitterRatio = 0.25, random = FixedRandom(0.0))
        assertEquals(6_000L, low.nextDelayMs())

        val high = ReconnectBackoff(initialDelayMs = 8_000, maxDelayMs = 60_000, jitterRatio = 0.25, random = FixedRandom(0.999_999))
        val highDelay = high.nextDelayMs()
        assertTrue("high jitter was $highDelay", highDelay in 9_990L..10_000L)

        val seeded = ReconnectBackoff(initialDelayMs = 1_000, maxDelayMs = 30_000, jitterRatio = 0.25, random = Random(7))
        repeat(200) {
            val base = seeded.peekBaseDelayMs()
            val delay = seeded.nextDelayMs()
            assertTrue("delay $delay below jitter floor for $base", delay >= (base * 0.75).toLong() - 1)
            assertTrue("delay $delay above jitter ceiling for $base", delay <= minOf((base * 1.25).toLong(), 30_000L))
        }
    }

    @Test
    fun jitteredDelayIsStillCapped() {
        val backoff = ReconnectBackoff(initialDelayMs = 30_000, maxDelayMs = 30_000, jitterRatio = 0.5, random = FixedRandom(0.999_999))
        assertEquals(30_000L, backoff.nextDelayMs())
    }

    @Test
    fun resetStartsOver() {
        val backoff = ReconnectBackoff(initialDelayMs = 500, maxDelayMs = 8_000, jitterRatio = 0.0)
        repeat(4) { backoff.nextDelayMs() }
        backoff.reset()
        assertEquals(0, backoff.attempt)
        assertEquals(500L, backoff.nextDelayMs())
        assertEquals(1_000L, backoff.nextDelayMs())
    }

    @Test(expected = IllegalArgumentException::class)
    fun capBelowInitialIsRejected() {
        ReconnectBackoff(initialDelayMs = 5_000, maxDelayMs = 1_000)
    }

    @Test(expected = IllegalArgumentException::class)
    fun jitterRatioOfOneIsRejected() {
        ReconnectBackoff(jitterRatio = 1.0)
    }

    private class FixedRandom(private val unit: Double) : Random() {
        override fun nextBits(bitCount: Int): Int = 0

        override fun nextDouble(): Double = unit
    }
}

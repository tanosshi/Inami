package com.tanos.inami.remote.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemotePositionInterpolatorTest {
    private var now = 1_000L
    private val interpolator = RemotePositionInterpolator(monotonicClockMs = { now }, maxExtrapolationMs = 5_000)

    private fun playing(positionMs: Long, durationMs: Long = 200_000) =
        RemotePositionSnapshot(positionMs = positionMs, durationMs = durationMs, isPlaying = true)

    private fun position(): Long = interpolator.estimate()!!.positionMs

    @Test
    fun noSnapshotMeansNoEstimate() {
        assertNull(interpolator.estimate())
    }

    @Test
    fun advancesBetweenAuthoritativeUpdatesWhilePlaying() {
        interpolator.update(playing(10_000))
        now += 250
        assertEquals(10_250L, position())
        now += 250
        assertEquals(10_500L, position())
        assertFalse(interpolator.estimate()!!.isStale)
    }

    @Test
    fun pausedPositionDoesNotMoveOrGoStale() {
        interpolator.update(RemotePositionSnapshot(positionMs = 10_000, durationMs = 200_000, isPlaying = false))
        now += 60_000
        val estimate = interpolator.estimate()!!
        assertEquals(10_000L, estimate.positionMs)
        assertFalse(estimate.isPlaying)
        assertFalse(estimate.isStale)
    }

    @Test
    fun bufferingPositionDoesNotMove() {
        interpolator.update(
            RemotePositionSnapshot(positionMs = 10_000, durationMs = 200_000, isPlaying = true, isBuffering = true),
        )
        now += 2_000
        assertEquals(10_000L, position())
    }

    @Test
    fun clampsToTrackBounds() {
        interpolator.update(playing(199_800))
        now += 1_000
        assertEquals(200_000L, position())

        interpolator.update(playing(-50))
        assertEquals(0L, position())

        interpolator.update(playing(300_000))
        assertEquals(200_000L, position())
    }

    @Test
    fun unknownDurationOnlyClampsAtZero() {
        interpolator.update(playing(1_000, durationMs = 0))
        now += 3_000
        assertEquals(4_000L, position())
    }

    @Test
    fun snapsToEveryAuthoritativeUpdate() {
        interpolator.update(playing(10_000))
        now += 2_000
        assertEquals(12_000L, position())

        interpolator.update(playing(5_000))
        assertEquals(5_000L, position())
    }

    @Test
    fun freezesAndMarksStaleWhenUpdatesStop() {
        interpolator.update(playing(10_000))
        now += 6_000
        val estimate = interpolator.estimate()!!
        assertEquals(15_000L, estimate.positionMs)
        assertTrue(estimate.isStale)

        now += 60_000
        assertEquals(15_000L, position())
    }

    @Test
    fun connectionLossIsStaleImmediatelyAndOnlyExtrapolatesBriefly() {
        interpolator.update(playing(10_000))
        interpolator.onConnectionLost()
        assertTrue(interpolator.estimate()!!.isStale)

        now += 1_000
        assertEquals(11_000L, position())
        now += 60_000
        assertEquals(15_000L, position())

        interpolator.update(playing(40_000))
        val reconnected = interpolator.estimate()!!
        assertEquals(40_000L, reconnected.positionMs)
        assertFalse(reconnected.isStale)
    }

    @Test
    fun clockGoingBackwardsNeverRewinds() {
        interpolator.update(playing(10_000))
        now -= 500
        assertEquals(10_000L, position())
    }

    @Test
    fun clearDropsTheEstimate() {
        interpolator.update(playing(10_000))
        interpolator.clear()
        assertNull(interpolator.estimate())
    }
}

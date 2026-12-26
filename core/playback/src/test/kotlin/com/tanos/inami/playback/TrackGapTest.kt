package com.tanos.inami.playback

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@Config(sdk = [34])
@RunWith(RobolectricTestRunner::class)
class TrackGapTest {
    private val gap = TrackGap(RuntimeEnvironment.getApplication())
    private var started = 0

    @Test
    fun `the next song starts after the wait and never looks paused`() = runTest {
        gap.start(backgroundScope, 3_000L) { started++; gap.onPlaying(backgroundScope) }
        advanceTimeBy(2_999L)
        assertEquals(0, started)
        assertTrue(gap.waiting.value)
        advanceTimeBy(2L)
        assertEquals(1, started)
        assertTrue(gap.waiting.value)
        advanceTimeBy(1_000L)
        assertFalse(gap.waiting.value)
    }

    @Test
    fun `a pause during the wait stays a pause`() = runTest {
        gap.start(backgroundScope, 3_000L) { started++ }
        advanceTimeBy(1_000L)
        gap.cancel()
        assertFalse(gap.waiting.value)
        advanceTimeBy(10_000L)
        assertEquals(0, started)
    }

    @Test
    fun `playing during the wait does not start the song again later`() = runTest {
        gap.start(backgroundScope, 3_000L) { started++ }
        advanceTimeBy(1_000L)
        gap.onPlaying(backgroundScope)
        runCurrent()
        advanceTimeBy(10_000L)
        assertEquals(0, started)
        assertFalse(gap.waiting.value)
    }
}

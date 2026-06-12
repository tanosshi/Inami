package com.tanos.inami.playback

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SleepTimerControllerImplTest {

    private fun controller(dispatcher: TestDispatcher) =
        SleepTimerControllerImpl(defaultDispatcher = dispatcher, mainDispatcher = dispatcher)

    @Test
    fun manualTimer_walksRunningThenInactive() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val timer = controller(dispatcher)

        assertEquals(SleepTimerState.Inactive, timer.state.value)

        timer.start(durationMs = 3_000, fadeOut = false)
        runCurrent()
        assertTrue("expected Running", timer.state.value is SleepTimerState.Running)

        advanceTimeBy(4_000)
        advanceUntilIdle()
        assertEquals(SleepTimerState.Inactive, timer.state.value)
    }

    @Test
    fun extend_pushesRunningEndForward() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val timer = controller(dispatcher)

        timer.start(durationMs = 5_000, fadeOut = false)
        runCurrent()
        val before = timer.state.value as SleepTimerState.Running

        timer.extend(10_000)
        val after = timer.state.value as SleepTimerState.Running
        assertTrue("end time should move forward", after.endUptimeMs > before.endUptimeMs)
    }

    @Test
    fun endOfTrack_setsEndOfTrackState() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val timer = controller(dispatcher)

        timer.startEndOfTrack()
        assertEquals(SleepTimerState.EndOfTrack, timer.state.value)

        timer.endOfTrackListener.onPlaybackStateChanged(androidx.media3.common.Player.STATE_ENDED)
        assertEquals(SleepTimerState.Inactive, timer.state.value)
    }

    @Test
    fun extend_isNoOpWhenInactive() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val timer = controller(dispatcher)

        timer.extend(10_000)
        assertEquals(SleepTimerState.Inactive, timer.state.value)
    }

    @Test
    fun cancel_returnsToInactive() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val timer = controller(dispatcher)

        timer.start(durationMs = 60_000, fadeOut = false)
        runCurrent()
        assertTrue(timer.state.value is SleepTimerState.Running)

        timer.cancel()
        assertEquals(SleepTimerState.Inactive, timer.state.value)
    }
}

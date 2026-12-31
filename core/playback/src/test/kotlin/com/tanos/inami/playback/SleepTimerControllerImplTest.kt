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
            .apply { now = { dispatcher.scheduler.currentTime } }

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
    fun pause_freezesRemainingAndResumeRunsItOut() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val timer = controller(dispatcher)

        timer.start(durationMs = 60_000, fadeOut = false)
        runCurrent()
        timer.pause()
        val paused = timer.state.value as SleepTimerState.Paused
        assertTrue(paused.remainingMs in 1..60_000)

        timer.extend(5_000)
        assertEquals(paused.remainingMs + 5_000, (timer.state.value as SleepTimerState.Paused).remainingMs)

        timer.resume()
        runCurrent()
        assertTrue("expected Running", timer.state.value is SleepTimerState.Running)

        timer.cancel()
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

    @Test
    fun timerEndingNearTheEndOfASong_letsTheSongFinish() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val timer = controller(dispatcher)
        val player = StubPlayer(durationMs = 200_000, positionMs = 100_000)
        timer.attach(player.proxy)

        timer.start(durationMs = 0, fadeOut = false)
        advanceUntilIdle()

        assertEquals(SleepTimerState.EndOfTrack, timer.state.value)
        assertEquals(0, player.pauses)
    }

    @Test
    fun timerEndingFarFromTheEndOfASong_pausesNow() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val timer = controller(dispatcher)
        val player = StubPlayer(durationMs = 600_000, positionMs = 100_000)
        timer.attach(player.proxy)

        timer.start(durationMs = 0, fadeOut = false)
        advanceUntilIdle()

        assertEquals(SleepTimerState.Inactive, timer.state.value)
        assertEquals(1, player.pauses)
    }

    @Test
    fun extend_duringTheFadeKeepsPlaying() = runTest {
        val timer = controller(StandardTestDispatcher(testScheduler))
        val player = StubPlayer(durationMs = 600_000, positionMs = 100_000, volume = 1f)
        timer.attach(player.proxy)

        timer.start(durationMs = 5_000, fadeOut = true)
        advanceTimeBy(5_500)
        timer.extend(60_000)
        advanceTimeBy(30_000)
        assertEquals(0, player.pauses)
        assertTrue(timer.state.value is SleepTimerState.Running)

        advanceUntilIdle()
        assertEquals(1, player.pauses)
        assertEquals(SleepTimerState.Inactive, timer.state.value)
    }

    @Test
    fun endOfTrack_stopsARepeatedSongToo() = runTest {
        val timer = controller(StandardTestDispatcher(testScheduler))
        val player = StubPlayer(durationMs = 200_000, positionMs = 100_000)
        timer.attach(player.proxy)

        timer.startEndOfTrack()
        timer.endOfTrackListener.onMediaItemTransition(null, androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
        assertEquals(0, player.pauses)
        timer.endOfTrackListener.onMediaItemTransition(null, androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)

        assertEquals(SleepTimerState.Inactive, timer.state.value)
        assertEquals(1, player.pauses)
    }

    private class StubPlayer(private val durationMs: Long, private val positionMs: Long, private val volume: Float = 0f) {
        var pauses = 0
        val proxy: androidx.media3.common.Player = java.lang.reflect.Proxy.newProxyInstance(
            androidx.media3.common.Player::class.java.classLoader,
            arrayOf(androidx.media3.common.Player::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "isPlaying" -> true
                "getDuration" -> durationMs
                "getCurrentPosition" -> positionMs
                "getVolume" -> volume
                "getRepeatMode" -> androidx.media3.common.Player.REPEAT_MODE_OFF
                "getPlaybackParameters" -> androidx.media3.common.PlaybackParameters.DEFAULT
                "pause" -> { pauses++; null }
                else -> when (method.returnType) {
                    java.lang.Boolean.TYPE -> false
                    java.lang.Integer.TYPE -> 0
                    java.lang.Long.TYPE -> 0L
                    java.lang.Float.TYPE -> 0f
                    else -> null
                }
            }
        } as androidx.media3.common.Player
    }
}

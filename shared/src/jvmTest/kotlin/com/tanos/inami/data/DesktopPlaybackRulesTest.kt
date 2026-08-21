package com.tanos.inami.data

import com.tanos.inami.model.CrossfadeCurve
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.tanos.inami.playback.SleepTimerState

class DesktopPlaybackRulesTest {
    @Test
    fun bedtimeWindowMatchesAndroidAcrossMidnight() {
        assertTrue(DesktopAutomaticSleepRules.isWithinBedtimeWindow(23 * 60 + 30, 23 * 60))
        assertTrue(DesktopAutomaticSleepRules.isWithinBedtimeWindow(60, 23 * 60))
        assertEquals(41L, DesktopAutomaticSleepRules.bedtimeWindowKey(42L, 60, 23 * 60))
    }

    @Test
    fun crossfadeCurvesKeepBoundedEndpoints() {
        CrossfadeCurve.entries.forEach { curve ->
            assertEquals(1f, desktopCrossfadeLevels(0f, curve, 2f).first, 0.0001f)
            assertEquals(0f, desktopCrossfadeLevels(0f, curve, 2f).second, 0.0001f)
            assertEquals(0f, desktopCrossfadeLevels(1f, curve, 2f).first, 0.0001f)
            assertEquals(1f, desktopCrossfadeLevels(1f, curve, 2f).second, 0.0001f)
        }
    }

    @Test
    fun replayGainNeverClipsAboveUserVolume() {
        assertEquals(100, desktopNormalizedVolume(8.0, 1.0))
        assertTrue(desktopNormalizedVolume(-12.0, 1.0) < 100)
        assertTrue(desktopNormalizedVolume(-200.0, 1.0) >= 25)
    }

    @Test
    fun sleepTimerDoesNotResumeFromAStaleProcessClock() {
        assertEquals(SleepTimerState.Inactive, DesktopSleepTimerRestorationPolicy.stateAfterProcessRestart())
    }
}

package com.tanos.inami.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticSleepRulesTest {

    @Test
    fun `window opens at bedtime and closes after the window length`() {
        val bedtime = 22 * 60 // 22:00
        assertFalse(AutomaticSleepRules.isWithinBedtimeWindow(bedtime - 1, bedtime))
        assertTrue(AutomaticSleepRules.isWithinBedtimeWindow(bedtime, bedtime))
        assertTrue(
            AutomaticSleepRules.isWithinBedtimeWindow(
                bedtime + AutomaticSleepRules.BEDTIME_WINDOW_MINUTES - 1,
                bedtime,
            ),
        )
        assertFalse(
            AutomaticSleepRules.isWithinBedtimeWindow(
                bedtime + AutomaticSleepRules.BEDTIME_WINDOW_MINUTES,
                bedtime,
            ),
        )
    }

    @Test
    fun `window wraps past midnight`() {
        val bedtime = 23 * 60 // 23:00, window runs to 02:00
        assertTrue(AutomaticSleepRules.isWithinBedtimeWindow(30, bedtime)) // 00:30
        assertTrue(AutomaticSleepRules.isWithinBedtimeWindow(119, bedtime)) // 01:59
        assertFalse(AutomaticSleepRules.isWithinBedtimeWindow(120, bedtime)) // 02:00
    }

    @Test
    fun `early-morning bedtime keeps the window on the same day`() {
        val bedtime = 120 // 02:00
        assertTrue(AutomaticSleepRules.isWithinBedtimeWindow(180, bedtime)) // 03:00
        assertFalse(AutomaticSleepRules.isWithinBedtimeWindow(60, bedtime)) // 01:00 (before bedtime)
    }

    @Test
    fun `window key is stable across the midnight wrap`() {
        val bedtime = 23 * 60
        val dayKeyBeforeMidnight =
            AutomaticSleepRules.bedtimeWindowKey(localEpochDay = 100, nowMinutesOfDay = 23 * 60 + 30, bedtimeMinutes = bedtime)
        val dayKeyAfterMidnight =
            AutomaticSleepRules.bedtimeWindowKey(localEpochDay = 101, nowMinutesOfDay = 30, bedtimeMinutes = bedtime)
        assertEquals(dayKeyBeforeMidnight, dayKeyAfterMidnight)
    }

    @Test
    fun `same-day window key matches its epoch day`() {
        val bedtime = 120 // 02:00 → in-window instants are always past bedtime on the same day
        assertEquals(
            50L,
            AutomaticSleepRules.bedtimeWindowKey(localEpochDay = 50, nowMinutesOfDay = 180, bedtimeMinutes = bedtime),
        )
    }

    @Test
    fun `inactivity activates when any selected signal holds`() {
        assertTrue(AutomaticSleepRules.shouldTriggerInactivity(listOf(false, true, false)))
    }

    @Test
    fun `inactivity stays idle with no selected or held signals`() {
        assertFalse(AutomaticSleepRules.shouldTriggerInactivity(emptyList()))
        assertFalse(AutomaticSleepRules.shouldTriggerInactivity(listOf(false, false)))
    }
}

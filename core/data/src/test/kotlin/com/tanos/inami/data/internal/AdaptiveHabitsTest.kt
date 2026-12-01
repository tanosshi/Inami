package com.tanos.inami.data.internal

import com.tanos.inami.data.TelemetryHabit
import com.tanos.inami.model.DayPart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class AdaptiveHabitsTest {

    /** A Wednesday, so "today" is never part of the history. */
    private val today = LocalDate.of(2026, 11, 11).toEpochDay()

    private fun app(day: Long, hour: Int) = TelemetryHabit("app", "foreground", day, hour, 1)
    private fun open(id: Long, day: Long, hour: Int) = TelemetryHabit("playlistOpen", id.toString(), day, hour, 1)

    /** The app opened every morning and evening for [weeks] weeks before today. */
    private fun everyDay(weeks: Int) = (1..weeks * 7).flatMap { back -> listOf(app(today - back, 8), app(today - back, 19)) }

    private fun tuesdays(weeks: Int) = (1..weeks * 7).map { today - it }
        .filter { AdaptivePolicy.weekdayOf(it) == 2 }

    @Test
    fun `a playlist opened most tuesday mornings and rarely otherwise is a habit`() {
        val rows = everyDay(6) + tuesdays(6).map { open(7, it, 8) } + open(7, today - 3, 19)
        val habit = AdaptivePolicy.weeklyHabits(rows, today).single()
        assertEquals(7L, habit.playlistId)
        assertEquals(2, habit.weekday)
        assertEquals(DayPart.MORNING, habit.part)
        assertEquals(6, habit.hits)
    }

    @Test
    fun `an everyday playlist is never a weekday habit`() {
        val rows = everyDay(6) + (1..42).map { open(9, today - it, 8) }
        assertTrue(AdaptivePolicy.weeklyHabits(rows, today).isEmpty())
    }

    @Test
    fun `three tuesdays are not enough to be sure`() {
        val rows = everyDay(3) + tuesdays(3).map { open(7, it, 8) }
        assertTrue(AdaptivePolicy.weeklyHabits(rows, today).isEmpty())
    }

    @Test
    fun `a playlist also opened on other mornings is not a tuesday habit`() {
        val otherMornings = (1..42).map { today - it }.filter { AdaptivePolicy.weekdayOf(it) in setOf(4, 5) }
        val rows = everyDay(6) + tuesdays(6).map { open(7, it, 8) } + otherMornings.map { open(7, it, 9) }
        assertTrue(AdaptivePolicy.weeklyHabits(rows, today).isEmpty())
    }

    @Test
    fun `a habit that stopped lately is dropped`() {
        val rows = everyDay(8) + tuesdays(8).drop(2).map { open(7, it, 8) }
        assertTrue(AdaptivePolicy.weeklyHabits(rows, today).isEmpty())
    }

    @Test
    fun `after midnight still counts as the night before`() {
        val slot = AdaptivePolicy.slotOf(today, 1)
        assertEquals(today - 1, slot.day)
        assertEquals(DayPart.NIGHT, slot.part)
    }

    @Test
    fun `slow hours need several slow starts on different days`() {
        val slow = (1..3).flatMap { day -> listOf(AdaptivePolicy.HourSample(day.toLong(), 8, 3, 8_000)) }
        val fine = (1..10).map { day -> AdaptivePolicy.HourSample(day.toLong(), 20, 3, 1_500) }
        assertEquals(listOf(8), AdaptivePolicy.roughHours(slow + fine, emptyList()))
        assertTrue(AdaptivePolicy.roughHours(listOf(AdaptivePolicy.HourSample(1, 8, 6, 60_000)), emptyList()).isEmpty())
        assertTrue(
            AdaptivePolicy.roughHours(
                (1..3).map { day -> AdaptivePolicy.HourSample(day.toLong(), 8, 2, 30_000) },
                emptyList(),
            ).isEmpty(),
        )
    }

    @Test
    fun `warm picks favour songs finished around slow hours`() {
        val plays = listOf(1L to 8, 1L to 9, 2L to 20, 3L to 7, 3L to 23)
        assertEquals(listOf(1L, 3L), AdaptivePolicy.warmPicks(plays, roughHours = listOf(8)))
    }

    @Test
    fun `next warm run is an hour before the next slow hour`() {
        val now = LocalDateTime.of(2026, 11, 11, 6, 0)
        assertEquals(60 * 60_000L, AdaptivePolicy.nextWarmDelayMs(now, listOf(8)))
        val late = LocalDateTime.of(2026, 11, 11, 7, 50)
        assertEquals((23 * 60 + 10) * 60_000L, AdaptivePolicy.nextWarmDelayMs(late, listOf(8)))
    }
}

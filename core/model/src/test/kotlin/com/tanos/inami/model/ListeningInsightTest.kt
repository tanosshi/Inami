package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class ListeningInsightTest {

    private val zone = ZoneId.of("Europe/Amsterdam")

    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant()

    private fun sec(text: String) = at(text).epochSecond

    @Test
    fun `week starts at local midnight on the locale's first day`() {
        val window = InsightRange.WEEK.window(at("2026-12-17T21:30"), zone, DayOfWeek.MONDAY)
        assertEquals(sec("2026-12-14T00:00"), window.startSec)
        assertEquals(LocalDate.parse("2026-12-14"), window.firstDay)
        val sundayFirst = InsightRange.WEEK.window(at("2026-12-17T21:30"), zone, DayOfWeek.SUNDAY)
        assertEquals(sec("2026-12-13T00:00"), sundayFirst.startSec)
    }

    @Test
    fun `previous window covers the same elapsed stretch`() {
        val window = InsightRange.WEEK.window(at("2026-12-16T12:00"), zone, DayOfWeek.MONDAY)
        assertEquals(sec("2026-12-07T00:00"), window.previousStartSec)
        assertEquals(window.endSec - window.startSec, window.previousEndSec!! - window.previousStartSec!!)
    }

    @Test
    fun `previous month never runs into the current one`() {
        val window = InsightRange.MONTH.window(at("2026-03-31T23:00"), zone, DayOfWeek.MONDAY)
        assertEquals(sec("2026-02-01T00:00"), window.previousStartSec)
        assertEquals(window.startSec, window.previousEndSec)
    }

    @Test
    fun `week survives a daylight saving change`() {
        val window = InsightRange.WEEK.window(at("2026-03-31T10:00"), zone, DayOfWeek.MONDAY)
        assertEquals(sec("2026-03-30T00:00"), window.startSec)
        assertEquals(sec("2026-03-23T00:00"), window.previousStartSec)
    }

    @Test
    fun `all time has no comparison`() {
        val window = InsightRange.ALL_TIME.window(at("2026-12-17T21:30"), zone, DayOfWeek.MONDAY)
        assertEquals(0L, window.startSec)
        assertNull(window.previousStartSec)
        assertNull(window.firstDay)
    }

    @Test
    fun `longest streak counts consecutive days only`() {
        val days = listOf("2026-12-01", "2026-12-02", "2026-12-03", "2026-12-05", "2026-12-06").map(LocalDate::parse)
        assertEquals(3, longestStreak(days))
        assertEquals(0, longestStreak(emptyList()))
    }

    @Test
    fun `current streak keeps counting from yesterday until today is over`() {
        val today = LocalDate.parse("2026-12-17")
        val days = setOf("2026-12-14", "2026-12-15", "2026-12-16").map(LocalDate::parse).toSet()
        assertEquals(3, currentStreak(days, today))
        assertEquals(4, currentStreak(days + today, today))
        assertEquals(0, currentStreak(setOf(LocalDate.parse("2026-12-10")), today))
    }

    @Test
    fun `completion rate and trend`() {
        val totals = InsightTotals(listenedMs = 3_600_000L, plays = 3, starts = 4, songs = 3, artists = 2)
        assertEquals(0.75f, totals.completionRate!!, 0.001f)
        assertNull(InsightTotals.Empty.completionRate)
        val window = InsightRange.WEEK.window(at("2026-12-17T21:30"), zone, DayOfWeek.MONDAY)
        val insight = ListeningInsight(
            range = InsightRange.WEEK,
            window = window,
            totals = totals,
            previous = totals.copy(listenedMs = 2_400_000L),
            discovery = InsightDiscovery(newSongs = 1, newSongMs = 600_000L),
            days = emptyList(),
            hourMs = List(24) { if (it == 22) 10L else 0L },
            weekdayMs = List(7) { 0L },
            sessions = 2,
            longestStreak = 0,
            currentStreak = 0,
            firstPlayDay = null,
            songs = emptyList(),
            artists = emptyList(),
            albums = emptyList(),
            genres = emptyList(),
        )
        assertEquals(0.5f, insight.trend!!, 0.001f)
        assertEquals(22, insight.peakHour)
        assertNull(insight.peakWeekday)
        assertEquals(1_800_000L, insight.averageSessionMs)
        assertEquals(1f / 3f, insight.discoveryRate!!, 0.001f)
    }
}

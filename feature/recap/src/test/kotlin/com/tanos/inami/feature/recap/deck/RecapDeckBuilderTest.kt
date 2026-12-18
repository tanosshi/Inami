package com.tanos.inami.feature.recap.deck

import com.tanos.inami.model.RecapArtwork
import com.tanos.inami.model.RecapHabits
import com.tanos.inami.model.RecapMonth
import com.tanos.inami.model.RecapStory
import com.tanos.inami.model.YearRecap
import com.tanos.inami.model.YearRecapSong
import com.tanos.inami.model.YearRecapTotals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class RecapDeckBuilderTest {

    @Test
    fun quietYearKeepsOnlyOpeningTimeAndSummary() {
        val deck = RecapDeckBuilder.build(story(plays = 4, habits = busyHabits()))
        assertEquals(
            listOf(RecapChapter.Opening::class, RecapChapter.Time::class, RecapChapter.Summary::class),
            deck.chapters.map { it::class },
        )
        assertTrue((deck.chapters.first() as RecapChapter.Opening).quiet)
    }

    @Test
    fun missingTelemetryLeavesNoHabitsChapter() {
        val deck = RecapDeckBuilder.build(story(plays = 400, habits = null))
        assertTrue(deck.chapters.none { it is RecapChapter.Habits })
    }

    @Test
    fun habitsBelowThresholdAreDroppedAndTheRestCapped() {
        val notes = RecapDeckBuilder.habitNotes(story(plays = 400, habits = busyHabits()))
        assertEquals(5, notes.size)
        val deck = RecapDeckBuilder.build(story(plays = 400, habits = busyHabits()))
        assertEquals(4, deck.chapters.filterIsInstance<RecapChapter.Habits>().single().notes.size)

        val sparse = busyHabits().copy(shuffleOnCount = 4, sleepTimerCount = 2, ambienceMs = 29 * 60_000L)
        val kept = RecapDeckBuilder.habitNotes(story(plays = 400, habits = sparse)).map { it::class }
        assertEquals(listOf(HabitNote.RepeatOne::class, HabitNote.Equalizer::class), kept)
    }

    @Test
    fun erasMergeConsecutiveLeadersAndBreakOnGaps() {
        val months = listOf(
            month(1, "Harbor Lights"), month(2, "harbor lights"), month(3, "Mira Solenne"),
            month(4, null), month(5, "Mira Solenne"), month(6, "Mira Solenne"),
        )
        assertEquals(
            listOf(Era(1, 2, "Harbor Lights"), Era(3, 3, "Mira Solenne"), Era(5, 6, "Mira Solenne")),
            RecapDeckBuilder.eras(months),
        )
    }

    @Test
    fun seasonsNeedThreeActiveMonths() {
        assertNull(RecapDeckBuilder.seasons(listOf(month(1, "A"), month(2, "A"), month(3, null, ms = 0))))
        assertEquals(2, RecapDeckBuilder.seasons(listOf(month(1, "A"), month(2, "A", ms = 9_000_000L), month(3, "B")))?.peakMonth)
    }

    @Test
    fun clockFindsPeakHourDayPartAndWeekday() {
        val hours = LongArray(24) { 10L }.apply { this[20] = 500; this[19] = 300 }.toList()
        val week = listOf(1L, 1, 1, 1, 1, 2, 9)
        val clock = RecapDeckBuilder.clock(hours, week)!!
        assertEquals(20, clock.peakHour)
        assertEquals(DayPart.EVENING, clock.dayPart)
        assertEquals(DayOfWeek.SUNDAY, clock.topWeekday)
        assertEquals(11f / 16f, clock.weekendShare, 0.0001f)
        assertNull(RecapDeckBuilder.clock(List(24) { 0L }, week))
    }

    private fun month(month: Int, artist: String?, ms: Long = 3_600_000L) =
        RecapMonth(month, ms, plays = 20, leadArtist = artist, leadArtistPlays = if (artist == null) 0 else 6)

    private fun busyHabits() = RecapHabits(
        shuffleOnCount = 40,
        repeatOneCount = 12,
        sleepTimerCount = 9,
        sleepTimerGenre = "Ambient",
        sleepTimerMinutes = 30,
        ambienceMs = 5 * 3_600_000L,
        ambienceSound = "Rain",
        eqPreset = "Bass boost",
        eqPresetCount = 6,
    )

    private fun story(plays: Int, habits: RecapHabits?): RecapStory {
        val songs = (1..5).map { YearRecapSong(it.toLong(), "Song $it", "Artist", null, plays / 5, plays / 5, 0, 0, 1_000L, 0L, null) }
        return RecapStory(
            year = 2026,
            recap = YearRecap(
                year = 2026,
                totals = YearRecapTotals(5, 1, plays, plays, 0, 0, plays * 200_000L, 0L, 0L),
                topSongs = songs,
                mostSkippedSongs = emptyList(),
                topArtists = emptyList(),
                topAlbums = emptyList(),
                topGenres = emptyList(),
            ),
            inProgress = false,
            throughEpochDay = LocalDate.of(2026, 12, 31).toEpochDay(),
            rhythm = null,
            months = emptyList(),
            days = null,
            firstPlay = null,
            repeatDay = null,
            discoveries = null,
            topArtist = null,
            almostMadeIt = emptyList(),
            sources = null,
            habits = habits,
            artwork = RecapArtwork(),
        )
    }
}

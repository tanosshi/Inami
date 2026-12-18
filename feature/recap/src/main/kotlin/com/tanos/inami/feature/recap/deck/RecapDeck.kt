package com.tanos.inami.feature.recap.deck

import com.tanos.inami.model.GenrePlayCount
import com.tanos.inami.model.RecapArtistDetail
import com.tanos.inami.model.RecapDays
import com.tanos.inami.model.RecapDiscoveries
import com.tanos.inami.model.RecapCompletion
import com.tanos.inami.model.RecapMoment
import com.tanos.inami.model.RecapYearOverYear
import com.tanos.inami.model.RecapMonth
import com.tanos.inami.model.RecapRepeatDay
import com.tanos.inami.model.RecapSources
import com.tanos.inami.model.RecapStory
import com.tanos.inami.model.YearRecapAlbum
import com.tanos.inami.model.YearRecapSong
import java.time.DayOfWeek
import java.time.LocalDate

data class RecapDeck(val story: RecapStory, val chapters: List<RecapChapter>)

sealed interface RecapChapter {
    val label: String

    data class Opening(val year: Int, val inProgress: Boolean, val through: LocalDate, val quiet: Boolean) : RecapChapter {
        override val label = "Opening"
    }

    data class Time(
        val msPlayed: Long,
        val plays: Int,
        val songs: Int,
        val artists: Int,
        val firstPlay: RecapMoment?,
        val days: RecapDays?,
        val elsewhereMs: Long = 0L,
        val lastPlay: RecapMoment? = null,
        val completion: RecapCompletion? = null,
        val versusLastYear: RecapYearOverYear? = null,
    ) : RecapChapter {
        override val label = "Time"
    }

    data class Clock(
        val hourMs: List<Long>,
        val weekdayMs: List<Long>,
        val peakHour: Int,
        val dayPart: DayPart,
        val dayPartShare: Float,
        val topWeekday: DayOfWeek,
        val weekendShare: Float,
    ) : RecapChapter {
        override val label = "Your hours"
    }

    data class Seasons(val months: List<RecapMonth>, val peakMonth: Int, val eras: List<Era>) : RecapChapter {
        override val label = "Seasons"
    }

    data class Artist(val detail: RecapArtistDetail, val shareOfTime: Float, val monthsInRange: Int = 12) : RecapChapter {
        override val label = "Top artist"
    }

    data class Songs(val songs: List<YearRecapSong>) : RecapChapter {
        override val label = "Top songs"
    }

    data class Repeat(val day: RecapRepeatDay) : RecapChapter {
        override val label = "On repeat"
    }

    data class Almost(val songs: List<YearRecapSong>) : RecapChapter {
        override val label = "Almost made it"
    }

    data class Discoveries(val discoveries: RecapDiscoveries) : RecapChapter {
        override val label = "New to you"
    }

    data class Collection(val albums: List<YearRecapAlbum>, val genres: List<GenrePlayCount>) : RecapChapter {
        override val label = "Albums & genres"
    }

    data class Sources(val sources: RecapSources, val yearMs: Long) : RecapChapter {
        override val label = "Where it played"
    }

    data class Habits(val notes: List<HabitNote>) : RecapChapter {
        override val label = "Habits"
    }

    data object Summary : RecapChapter {
        override val label = "Your year"
    }
}

data class Era(val fromMonth: Int, val toMonth: Int, val artist: String)

enum class DayPart(val phrase: String, val hours: IntRange) {
    LATE_NIGHT("after midnight", 0..4),
    MORNING("in the morning", 5..11),
    AFTERNOON("in the afternoon", 12..16),
    EVENING("in the evening", 17..20),
    NIGHT("at night", 21..23),
}

sealed interface HabitNote {
    data class SleepTimer(val count: Int, val genre: String?, val minutes: Int?) : HabitNote
    data class Ambience(val ms: Long, val sound: String?) : HabitNote
    data class Shuffle(val count: Int) : HabitNote
    data class RepeatOne(val count: Int) : HabitNote
    data class Equalizer(val preset: String, val count: Int) : HabitNote
}

object RecapDeckBuilder {

    fun build(story: RecapStory): RecapDeck {
        val recap = story.recap
        val totals = recap.totals
        val through = LocalDate.ofEpochDay(story.throughEpochDay)
        val quiet = totals.plays < QUIET_PLAYS
        val chapters = buildList {
            add(RecapChapter.Opening(story.year, story.inProgress, through, quiet))
            add(
                RecapChapter.Time(
                    msPlayed = story.listeningMs,
                    plays = totals.plays,
                    songs = totals.songs,
                    artists = totals.artists,
                    firstPlay = story.firstPlay,
                    days = story.days,
                    elsewhereMs = story.elsewhere?.ms ?: 0L,
                    lastPlay = story.lastPlay,
                    completion = story.completion,
                    versusLastYear = story.versusLastYear,
                ),
            )
            if (!quiet) {
                story.rhythm?.let { clock(it.hourMs, it.weekdayMs) }?.let(::add)
                seasons(story.months)?.let(::add)
                story.topArtist?.takeIf { it.plays >= MIN_ARTIST_PLAYS }?.let {
                    add(
                        RecapChapter.Artist(
                            detail = it,
                            shareOfTime = if (totals.msPlayed > 0) it.msPlayed.toFloat() / totals.msPlayed else 0f,
                            monthsInRange = story.days?.monthsInRange ?: 12,
                        ),
                    )
                }
                recap.topSongs.filter { it.plays > 0 }.take(TOP_SONGS).takeIf { it.size >= MIN_TOP_SONGS }
                    ?.let { add(RecapChapter.Songs(it)) }
                story.repeatDay?.let { add(RecapChapter.Repeat(it)) }
                story.almostMadeIt.takeIf { it.isNotEmpty() }?.let { add(RecapChapter.Almost(it)) }
                story.discoveries?.let { add(RecapChapter.Discoveries(it)) }
                collection(recap.topAlbums, recap.topGenres)?.let(::add)
                story.sources?.let { add(RecapChapter.Sources(it, story.listeningMs)) }
                habitNotes(story).take(MAX_HABIT_NOTES).takeIf { it.isNotEmpty() }?.let { add(RecapChapter.Habits(it)) }
            }
            add(RecapChapter.Summary)
        }
        return RecapDeck(story, chapters)
    }

    fun clock(hourMs: List<Long>, weekdayMs: List<Long>): RecapChapter.Clock? {
        val total = hourMs.sum()
        if (total <= 0L || hourMs.size != 24 || weekdayMs.size != 7) return null
        val part = DayPart.entries.maxBy { part -> part.hours.sumOf { hourMs[it] } }
        val weekTotal = weekdayMs.sum().coerceAtLeast(1L)
        return RecapChapter.Clock(
            hourMs = hourMs,
            weekdayMs = weekdayMs,
            peakHour = hourMs.indices.maxBy { hourMs[it] },
            dayPart = part,
            dayPartShare = part.hours.sumOf { hourMs[it] }.toFloat() / total,
            topWeekday = DayOfWeek.of(weekdayMs.indices.maxBy { weekdayMs[it] } + 1),
            weekendShare = (weekdayMs[5] + weekdayMs[6]).toFloat() / weekTotal,
        )
    }

    fun seasons(months: List<RecapMonth>): RecapChapter.Seasons? {
        if (months.count { it.msPlayed > 0 } < MIN_SEASON_MONTHS) return null
        return RecapChapter.Seasons(months, months.maxBy { it.msPlayed }.month, eras(months))
    }

    fun eras(months: List<RecapMonth>): List<Era> {
        val eras = mutableListOf<Era>()
        months.sortedBy { it.month }.forEach { month ->
            val artist = month.leadArtist ?: return@forEach
            val last = eras.lastOrNull()
            if (last != null && last.artist.equals(artist, ignoreCase = true) && last.toMonth == month.month - 1) {
                eras[eras.lastIndex] = last.copy(toMonth = month.month)
            } else {
                eras += Era(month.month, month.month, artist)
            }
        }
        return eras
    }

    private fun collection(albums: List<YearRecapAlbum>, genres: List<GenrePlayCount>): RecapChapter.Collection? {
        val playedAlbums = albums.filter { it.playCount > 0 && !it.name.equals("<unknown>", ignoreCase = true) }.take(4)
        val playedGenres = genres.filter { it.playCount > 0 && it.genre.isNotBlank() }.take(3)
        if (playedAlbums.size < 2 && playedGenres.size < 2) return null
        return RecapChapter.Collection(playedAlbums, playedGenres)
    }

    fun habitNotes(story: RecapStory): List<HabitNote> {
        val habits = story.habits ?: return emptyList()
        return buildList {
            if (habits.sleepTimerCount >= MIN_HABIT_COUNT) {
                add(HabitNote.SleepTimer(habits.sleepTimerCount, habits.sleepTimerGenre, habits.sleepTimerMinutes))
            }
            if (habits.ambienceMs >= MIN_AMBIENCE_MS) add(HabitNote.Ambience(habits.ambienceMs, habits.ambienceSound))
            if (habits.shuffleOnCount >= MIN_TOGGLE_COUNT) add(HabitNote.Shuffle(habits.shuffleOnCount))
            if (habits.repeatOneCount >= MIN_TOGGLE_COUNT) add(HabitNote.RepeatOne(habits.repeatOneCount))
            val preset = habits.eqPreset
            if (preset != null && habits.eqPresetCount >= MIN_HABIT_COUNT) add(HabitNote.Equalizer(preset, habits.eqPresetCount))
        }
    }

    private const val QUIET_PLAYS = 5
    private const val MIN_ARTIST_PLAYS = 5
    private const val TOP_SONGS = 5
    private const val MIN_TOP_SONGS = 3
    private const val MIN_SEASON_MONTHS = 3
    private const val MIN_HABIT_COUNT = 3
    private const val MAX_HABIT_NOTES = 4
    private const val MIN_TOGGLE_COUNT = 5
    private const val MIN_AMBIENCE_MS = 30 * 60_000L
}

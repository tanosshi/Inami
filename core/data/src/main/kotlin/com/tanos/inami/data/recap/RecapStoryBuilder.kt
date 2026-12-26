package com.tanos.inami.data.recap

import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.TelemetryTotal
import com.tanos.inami.database.RecapDayRow
import com.tanos.inami.database.RecapInsightsDao
import com.tanos.inami.database.RecapMonthArtistRow
import com.tanos.inami.database.RecapSongStatEntity
import com.tanos.inami.model.AmbienceSound
import com.tanos.inami.model.RecapArtistDetail
import com.tanos.inami.model.RecapArtwork
import com.tanos.inami.model.RecapCompletion
import com.tanos.inami.model.RecapDays
import com.tanos.inami.model.RecapDiscoveries
import com.tanos.inami.model.RecapElsewhere
import com.tanos.inami.model.RecapHabits
import com.tanos.inami.model.RecapMoment
import com.tanos.inami.model.RecapMonth
import com.tanos.inami.model.RecapNewArtist
import com.tanos.inami.model.RecapRepeatDay
import com.tanos.inami.model.RecapRhythm
import com.tanos.inami.model.RecapSources
import com.tanos.inami.model.RecapStory
import com.tanos.inami.model.RecapYearOverYear
import com.tanos.inami.model.YearRecap
import com.tanos.inami.model.YearRecapSong
import com.tanos.inami.model.isUnknownArtistName
import com.tanos.inami.model.recapKey
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class RecapStoryBuilder(
    private val playStats: PlayStatsRepository,
    private val insights: RecapInsightsDao,
    private val telemetry: TelemetryRepository,
    private val telemetryEnabled: suspend () -> Boolean,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val today: () -> LocalDate = { LocalDate.now(zone()) },
    private val elsewhere: suspend (year: Int, zone: ZoneId) -> RecapElsewhere? = { _, _ -> null },
) {

    suspend fun years(): List<Int> = playStats.recapYears()

    suspend fun build(year: Int): RecapStory {
        val recap = playStats.recap(year, TOP_LIMIT)
        val now = today()
        val inProgress = now.year == year
        val through = if (inProgress) now else LocalDate.of(year, 12, 31)
        val yearText = year.toString()
        val fromSec = LocalDate.of(year, 1, 1).atStartOfDay(ZoneOffset.UTC).toEpochSecond() - WINDOW_SLACK_SEC
        val toSec = LocalDate.of(year + 1, 1, 1).atStartOfDay(ZoneOffset.UTC).toEpochSecond() + WINDOW_SLACK_SEC

        if (recap.totals.starts == 0) return emptyStory(year, recap, inProgress, through)

        val dayRows = insights.days(yearText, fromSec, toSec)
        val monthArtists = insights.monthArtists(yearText, fromSec, toSec)
        val rhythm = rhythm(yearText, fromSec, toSec)
        val firstListen = insights.firstListen(yearText, fromSec, toSec)
            ?.let { RecapMoment(it.songId, it.title, it.artist, it.playedAtSec) }
        val repeat = insights.mostRepeatedDay(yearText, fromSec, toSec)
            ?.takeIf { it.plays >= MIN_REPEAT_PLAYS }
            ?.let { RecapRepeatDay(it.songId, it.title, it.artist, LocalDate.parse(it.day).toEpochDay(), it.plays) }
        val lastListen = if (inProgress) null else insights.lastListen(yearText, fromSec, toSec)
            ?.let { RecapMoment(it.songId, it.title, it.artist, it.playedAtSec) }
            ?.takeIf { it.playedAtSec != firstListen?.playedAtSec }
        val completion = insights.countedStarts(yearText, fromSec, toSec)
            .takeIf { it.starts >= MIN_COMPLETION_STARTS }
            ?.let { RecapCompletion(it.starts, it.plays) }
        val almost = insights.almostMadeIt(yearText, fromSec, toSec, MIN_ALMOST_STARTS, ALMOST_LIMIT).map { it.toRecapSong() }
        val topArtist = topArtist(year, recap, monthArtists)
        val discoveries = discoveries(year, recap)
        val telemetryTotals = coveredTelemetry(year, recap)
        val scrobbled = elsewhere(year, zone())
        val sources = (telemetryTotals?.let(::telemetrySources) ?: historySources(yearText, fromSec, toSec))
            .copy(elsewhereMs = scrobbled?.ms ?: 0L)

        return RecapStory(
            year = year,
            recap = recap,
            inProgress = inProgress,
            throughEpochDay = through.toEpochDay(),
            rhythm = rhythm,
            months = months(dayRows, monthArtists),
            days = days(dayRows, through, historyStartsThisYear = insights.earliestBefore(year) == 0L),
            firstPlay = firstListen,
            repeatDay = repeat,
            discoveries = discoveries,
            topArtist = topArtist,
            almostMadeIt = almost,
            sources = sources.takeIf { it.totalMs >= MIN_SOURCE_MS },
            habits = telemetryTotals?.let(::habits)?.takeIf { !it.isEmpty },
            artwork = artwork(year, recap, almost, listOfNotNull(firstListen, lastListen), repeat, monthArtists, discoveries),
            elsewhere = scrobbled,
            lastPlay = lastListen,
            completion = completion,
            versusLastYear = yearOverYear(year, through, inProgress),
        )
    }

    private fun emptyStory(year: Int, recap: YearRecap, inProgress: Boolean, through: LocalDate) = RecapStory(
        year = year,
        recap = recap,
        inProgress = inProgress,
        throughEpochDay = through.toEpochDay(),
        rhythm = null,
        months = emptyList(),
        days = null,
        firstPlay = null,
        repeatDay = null,
        discoveries = null,
        topArtist = null,
        almostMadeIt = emptyList(),
        sources = null,
        habits = null,
        artwork = RecapArtwork(),
    )

    /** Needs history from the start of the previous year, or the comparison would credit the app's first months as growth. */
    private suspend fun yearOverYear(year: Int, through: LocalDate, inProgress: Boolean): RecapYearOverYear? {
        val previous = year - 1
        val firstEver = insights.firstEverPlaySec() ?: return null
        val previousStart = LocalDate.of(previous, 1, 1).atStartOfDay(zone()).toEpochSecond()
        if (firstEver > previousStart + HISTORY_GRACE_SEC) return null
        val throughDay = if (inProgress) through.dayOfYear else 366
        fun window(of: Int) = LocalDate.of(of, 1, 1).atStartOfDay(ZoneOffset.UTC).toEpochSecond() - WINDOW_SLACK_SEC to
            LocalDate.of(of + 1, 1, 1).atStartOfDay(ZoneOffset.UTC).toEpochSecond() + WINDOW_SLACK_SEC
        val (thisFrom, thisTo) = window(year)
        val (previousFrom, previousTo) = window(previous)
        val previousMs = insights.listenedThrough(previous.toString(), previousFrom, previousTo, throughDay)
        if (previousMs < MIN_YEAR_OVER_YEAR_MS) return null
        val thisMs = insights.listenedThrough(year.toString(), thisFrom, thisTo, throughDay)
        return RecapYearOverYear(previous, thisMs, previousMs, sameStretch = inProgress)
    }

    private suspend fun rhythm(year: String, fromSec: Long, toSec: Long): RecapRhythm? {
        val hours = LongArray(24)
        insights.hours(year, fromSec, toSec).forEach { if (it.bucket in 0..23) hours[it.bucket] += it.msPlayed }
        val weekdays = LongArray(7)
        // %w counts from Sunday; the story reads Monday first.
        insights.weekdays(year, fromSec, toSec).forEach { if (it.bucket in 0..6) weekdays[(it.bucket + 6) % 7] += it.msPlayed }
        if (hours.sum() < MIN_RHYTHM_MS) return null
        return RecapRhythm(hours.toList(), weekdays.toList())
    }

    private fun months(dayRows: List<RecapDayRow>, artists: List<RecapMonthArtistRow>): List<RecapMonth> {
        val ms = LongArray(12)
        val plays = IntArray(12)
        dayRows.forEach { row ->
            val month = row.day.substring(5, 7).toIntOrNull() ?: return@forEach
            ms[month - 1] += row.msPlayed
            plays[month - 1] += row.plays
        }
        val leaders = artists.filter { it.artist.isRealName() }
            .groupBy { it.month }
            .mapValues { (_, rows) -> rows.maxWith(compareBy<RecapMonthArtistRow> { it.plays }.thenBy { it.msPlayed }) }
        return (1..12).map { month ->
            val lead = leaders[month]?.takeIf { it.plays >= MIN_MONTH_LEAD_PLAYS }
            RecapMonth(month, ms[month - 1], plays[month - 1], lead?.artist?.trim(), lead?.plays ?: 0)
        }
    }

    private fun days(rows: List<RecapDayRow>, through: LocalDate, historyStartsThisYear: Boolean): RecapDays? {
        val active = rows.filter { it.msPlayed > 0 }.map { LocalDate.parse(it.day).toEpochDay() to it.msPlayed }
        if (active.isEmpty()) return null
        val rangeStart = if (historyStartsThisYear) LocalDate.ofEpochDay(active.first().first) else through.withDayOfYear(1)
        var best = 1
        var bestStart = active.first().first
        var run = 1
        var runStart = active.first().first
        for (i in 1 until active.size) {
            if (active[i].first == active[i - 1].first + 1) run++ else {
                run = 1
                runStart = active[i].first
            }
            if (run > best) {
                best = run
                bestStart = runStart
            }
        }
        val peak = active.maxBy { it.second }
        return RecapDays(
            activeDays = active.size,
            daysInRange = (through.toEpochDay() - rangeStart.toEpochDay() + 1).toInt(),
            monthsInRange = through.monthValue - rangeStart.monthValue + 1,
            longestStreak = best,
            streakStartEpochDay = bestStart,
            peakEpochDay = peak.first,
            peakMs = peak.second,
        )
    }

    private suspend fun topArtist(year: Int, recap: YearRecap, monthArtists: List<RecapMonthArtistRow>): RecapArtistDetail? {
        val artist = recap.topArtists.firstOrNull { it.name.isRealName() } ?: return null
        val songs = insights.artistSongs(year, artist.name)
        if (songs.isEmpty()) return null
        val key = recapKey(artist.name)
        val top = songs.first()
        return RecapArtistDetail(
            name = artist.name.trim(),
            plays = artist.playCount,
            msPlayed = artist.msPlayed,
            songCount = artist.songCount,
            firstPlayedSec = songs.minOf { it.firstPlayedSec },
            topSongTitle = top.title.takeIf { top.plays > 0 },
            topSongPlays = top.plays,
            activeMonths = monthArtists.count { recapKey(it.artist) == key && it.msPlayed > 0 },
        )
    }

    private suspend fun discoveries(year: Int, recap: YearRecap): RecapDiscoveries? {
        val earliest = insights.earliestBefore(year)
        val yearStartSec = LocalDate.of(year, 1, 1).atStartOfDay(zone()).toEpochSecond()
        if (earliest <= 0L || earliest > yearStartSec - MIN_HISTORY_BEFORE_SEC) return null
        val fresh = insights.newArtists(year).filter { it.name.isRealName() }
        if (fresh.isEmpty()) return null
        val newMs = insights.newTrackMs(year)
        return RecapDiscoveries(
            newArtistCount = fresh.size,
            artistCount = recap.totals.artists,
            newSongShareOfTime = if (recap.totals.msPlayed > 0) newMs.toFloat() / recap.totals.msPlayed else 0f,
            newArtists = fresh.take(DISCOVERY_LIMIT).map { RecapNewArtist(it.name.trim(), it.plays, it.firstPlayedSec) },
            newSongCount = insights.newTrackCount(year),
        )
    }

    private suspend fun coveredTelemetry(year: Int, recap: YearRecap): List<TelemetryTotal>? {
        if (!telemetryEnabled()) return null
        val oldest = telemetry.oldestEventAtMs() ?: return null
        val startMs = LocalDate.of(year, 1, 1).atStartOfDay(zone()).toInstant().toEpochMilli()
        val endMs = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone()).toInstant().toEpochMilli()
        val listenedFromMs = maxOf(startMs, recap.totals.firstPlayedSec * 1000L)
        if (oldest > listenedFromMs + TELEMETRY_START_GRACE_MS) return null
        val totals = telemetry.totalsBetween(startMs, endMs, TELEMETRY_CATEGORIES)
        val listenMs = totals.filter { it.category == "listen" && it.key.startsWith("source:") }.sumOf { it.value }
        if (listenMs < recap.totals.msPlayed * TELEMETRY_AGREEMENT) return null
        return totals
    }

    private fun telemetrySources(totals: List<TelemetryTotal>): RecapSources {
        fun ms(source: String) = totals.filter { it.category == "listen" && it.key == "source:$source" }.sumOf { it.value }
        return RecapSources(
            localMs = ms("LOCAL"),
            streamMs = ms("STREAM"),
            remoteMs = ms("REMOTE"),
            outsideLibraryMs = 0L,
            fromTelemetry = true,
        )
    }

    private suspend fun historySources(year: String, fromSec: Long, toSec: Long): RecapSources {
        val rows = insights.sources(year, fromSec, toSec).associate { it.kind to it.msPlayed }
        return RecapSources(
            localMs = rows["local"] ?: 0L,
            streamMs = rows["stream"] ?: 0L,
            remoteMs = 0L,
            outsideLibraryMs = rows["outside"] ?: 0L,
            fromTelemetry = false,
        )
    }

    private fun habits(totals: List<TelemetryTotal>): RecapHabits {
        fun of(category: String) = totals.filter { it.category == category }
        val sleep = of("sleepTimer")
        val timers = sleep.filter { it.key.startsWith("minutes:") }
        val genre = sleep.filter { it.key.startsWith("genre:") && it.key != "genre:Unknown" }
            .maxByOrNull { it.count }?.key?.removePrefix("genre:")
        val minutes = timers.maxByOrNull { it.count }?.key?.removePrefix("minutes:")?.toIntOrNull()
        val sound = of("ambienceSound").maxByOrNull { it.count }?.key
            ?.let { name -> AmbienceSound.entries.firstOrNull { it.name == name }?.label }
        val eq = of("eqPreset").filter { it.key.endsWith(":manual") }.maxByOrNull { it.count }
        val modes = of("playerMode")
        return RecapHabits(
            shuffleOnCount = modes.filter { it.key == "shuffleOn" }.sumOf { it.count }.toInt(),
            repeatOneCount = modes.filter { it.key == "repeat:ONE" }.sumOf { it.count }.toInt(),
            sleepTimerCount = timers.sumOf { it.count }.toInt(),
            sleepTimerGenre = genre,
            sleepTimerMinutes = minutes?.takeIf { it > 0 },
            ambienceMs = of("ambience").filter { it.key == "playingMs" }.sumOf { it.value },
            ambienceSound = sound,
            eqPreset = eq?.key?.substringBeforeLast(':'),
            eqPresetCount = eq?.count?.toInt() ?: 0,
        )
    }

    private suspend fun artwork(
        year: Int,
        recap: YearRecap,
        almost: List<YearRecapSong>,
        moments: List<RecapMoment>,
        repeat: RecapRepeatDay?,
        monthArtists: List<RecapMonthArtistRow>,
        discoveries: RecapDiscoveries?,
    ): RecapArtwork {
        val songIds = (recap.topSongs + almost).map { it.songId } + moments.map { it.songId } + listOfNotNull(repeat?.songId)
        val songs = insights.songArtwork(songIds.distinct()).associate { it.id to it.artworkUri }
        val covers = insights.artistCovers(year).associate { recapKey(it.name) to it.artworkUri }
        val artists = covers.toMutableMap()
        val named = (recap.topArtists.map { it.name } + monthArtists.map { it.artist } +
            discoveries?.newArtists.orEmpty().map { it.name }).map(::recapKey).distinct()
        if (named.isNotEmpty()) {
            insights.artistImages(named.take(MAX_ARTIST_IMAGE_LOOKUPS)).forEach { artists[recapKey(it.name)] = it.imageUri }
        }
        val albums = insights.albumCovers(year).associate { recapKey(it.name) + '\u001f' + recapKey(it.artist) to it.artworkUri }
        val shown = (recap.topSongs + almost).associate { it.songId to (it.album to it.artist) } +
            (moments.map { it.songId to (null to it.artist) } + listOfNotNull(repeat?.let { it.songId to (null to it.artist) }))
                .filter { (id, _) -> recap.topSongs.none { it.songId == id } && almost.none { it.songId == id } }
        val fallbacks = shown.mapNotNull { (id, meta) ->
            val (album, artist) = meta
            val cover = album?.let { albums[recapKey(it) + '\u001f' + recapKey(artist)] } ?: covers[recapKey(artist)]
            cover?.takeIf { it != songs[id] }?.let { id to it }
        }.toMap()
        return RecapArtwork(songs = songs, artists = artists, albums = albums, songFallbacks = fallbacks)
    }

    private fun String.isRealName(): Boolean = isNotBlank() && !isUnknownArtistName()

    private fun RecapSongStatEntity.toRecapSong() = YearRecapSong(
        songId = songId,
        title = title,
        artist = artist,
        album = album,
        plays = plays,
        starts = starts,
        skips = skips,
        earlySkips = earlySkips,
        msPlayed = msPlayed,
        lastPlayedSec = lastPlayedSec,
        sourceUrl = sourceUrl,
    )

    private companion object {
        const val TOP_LIMIT = 10
        const val ALMOST_LIMIT = 3
        const val MIN_ALMOST_STARTS = 3
        const val MIN_REPEAT_PLAYS = 3
        const val MIN_MONTH_LEAD_PLAYS = 3
        const val DISCOVERY_LIMIT = 5
        const val MAX_ARTIST_IMAGE_LOOKUPS = 400
        const val MIN_RHYTHM_MS = 30 * 60_000L
        const val MIN_SOURCE_MS = 60 * 60_000L
        const val MIN_COMPLETION_STARTS = 20
        const val MIN_YEAR_OVER_YEAR_MS = 60 * 60_000L
        const val HISTORY_GRACE_SEC = 14L * 86_400L
        const val WINDOW_SLACK_SEC = 86_400L

        const val MIN_HISTORY_BEFORE_SEC = 90L * 86_400L

        const val TELEMETRY_START_GRACE_MS = 6 * 60 * 60_000L
        const val TELEMETRY_AGREEMENT = 0.9
        val TELEMETRY_CATEGORIES = setOf("listen", "playerMode", "sleepTimer", "ambience", "ambienceSound", "eqPreset")
    }
}

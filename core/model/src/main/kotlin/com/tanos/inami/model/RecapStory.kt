package com.tanos.inami.model

data class RecapStory(
    val year: Int,
    val recap: YearRecap,
    val inProgress: Boolean,
    val throughEpochDay: Long,
    val rhythm: RecapRhythm?,
    val months: List<RecapMonth>,
    val days: RecapDays?,
    val firstPlay: RecapMoment?,
    val repeatDay: RecapRepeatDay?,
    val discoveries: RecapDiscoveries?,
    val topArtist: RecapArtistDetail?,
    val almostMadeIt: List<YearRecapSong>,
    val sources: RecapSources?,
    val habits: RecapHabits?,
    val artwork: RecapArtwork,
    val elsewhere: RecapElsewhere? = null,
    val lastPlay: RecapMoment? = null,
    val completion: RecapCompletion? = null,
    val versusLastYear: RecapYearOverYear? = null,
) {
    val isEmpty: Boolean get() = recap.totals.starts == 0

    /** Everything heard this year: measured plays on this phone plus scrobbles from other players. */
    val listeningMs: Long get() = recap.totals.msPlayed + (elsewhere?.ms ?: 0L)
}

/**
 * Listening scrobbled to Last.fm from other players, estimated start-to-start between scrobbles.
 * Scrobbles made by this phone are left out because their plays are already measured. [unsure] counts
 * scrobbles whose gap was too short or too long to trust and got a flat length instead.
 */
data class RecapElsewhere(val ms: Long, val scrobbles: Int, val unsure: Int)

/** Starts past the five-second floor and how many of them finished. */
data class RecapCompletion(val starts: Int, val finished: Int) {
    val rate: Float get() = if (starts > 0) finished.toFloat() / starts else 0f
}

/**
 * Listening on this phone against the year before. For a year in progress both sides stop at the same day of the
 * year ([sameStretch]), so December is not compared with a whole finished year.
 */
data class RecapYearOverYear(val previousYear: Int, val thisYearMs: Long, val previousYearMs: Long, val sameStretch: Boolean) {
    val differenceMs: Long get() = thisYearMs - previousYearMs
}

/** Listening time per local hour (24 entries, 0 = midnight) and per weekday (7 entries, Monday first). */
data class RecapRhythm(val hourMs: List<Long>, val weekdayMs: List<Long>) {
    val totalMs: Long get() = hourMs.sum()
}

data class RecapMonth(
    val month: Int,
    val msPlayed: Long,
    val plays: Int,
    val leadArtist: String?,
    val leadArtistPlays: Int,
)

data class RecapDays(
    val activeDays: Int,
    val daysInRange: Int,
    val monthsInRange: Int,
    val longestStreak: Int,
    val streakStartEpochDay: Long,
    val peakEpochDay: Long,
    val peakMs: Long,
)

data class RecapMoment(val songId: Long, val title: String, val artist: String, val playedAtSec: Long)

data class RecapRepeatDay(val songId: Long, val title: String, val artist: String, val epochDay: Long, val plays: Int)

data class RecapDiscoveries(
    val newArtistCount: Int,
    val artistCount: Int,
    val newSongShareOfTime: Float,
    val newArtists: List<RecapNewArtist>,
    val newSongCount: Int = 0,
)

data class RecapNewArtist(val name: String, val plays: Int, val firstPlayedSec: Long)

data class RecapArtistDetail(
    val name: String,
    val plays: Int,
    val msPlayed: Long,
    val songCount: Int,
    val firstPlayedSec: Long,
    val topSongTitle: String?,
    val topSongPlays: Int,
    val activeMonths: Int,
)

data class RecapSources(
    val localMs: Long,
    val streamMs: Long,
    val remoteMs: Long,
    val outsideLibraryMs: Long,
    val fromTelemetry: Boolean,
    val elsewhereMs: Long = 0L,
) {
    val totalMs: Long get() = localMs + streamMs + remoteMs + outsideLibraryMs + elsewhereMs
}

data class RecapHabits(
    val shuffleOnCount: Int,
    val repeatOneCount: Int,
    val sleepTimerCount: Int,
    val sleepTimerGenre: String?,
    val sleepTimerMinutes: Int?,
    val ambienceMs: Long,
    val ambienceSound: String?,
    val eqPreset: String?,
    val eqPresetCount: Int,
) {
    val isEmpty: Boolean
        get() = shuffleOnCount == 0 && repeatOneCount == 0 && sleepTimerCount == 0 && ambienceMs == 0L && eqPresetCount == 0
}

data class RecapArtwork(
    val songs: Map<Long, String> = emptyMap(),
    val artists: Map<String, String> = emptyMap(),
    val albums: Map<String, String> = emptyMap(),
    val songFallbacks: Map<Long, String> = emptyMap(),
) {
    fun song(id: Long?): String? = id?.let { songs[it] ?: songFallbacks[it] }
    fun songFallback(id: Long?): String? = id?.let(songFallbacks::get)
    fun artist(name: String?): String? = name?.let { artists[recapKey(it)] }
    fun album(name: String?, artist: String?): String? =
        if (name == null || artist == null) null else albums[recapKey(name) + '\u001f' + recapKey(artist)]
}

fun recapKey(text: String): String = text.trim().lowercase()

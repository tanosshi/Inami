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
) {
    val isEmpty: Boolean get() = recap.totals.starts == 0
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
) {
    val totalMs: Long get() = localMs + streamMs + remoteMs + outsideLibraryMs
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

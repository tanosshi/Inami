package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
data class LastFmPreferences(
    /** Tracks shorter than this are never scrobbled. Last.fm itself ignores anything under 30 s. */
    val minTrackSeconds: Int = 30,
    val scrobblePercent: Int = 50,
    val scrobbleAfterSeconds: Int = 240,
    val scrobbleRule: ScrobbleRule = ScrobbleRule.WHICHEVER_FIRST,
    val hiddenSurfaces: Set<LastFmSurface> = emptySet(),
    val libraryImport: LastFmLibraryImport = LastFmLibraryImport(),
) {
    /** Half the song or 4 minutes, and nothing under 30 seconds: what Last.fm itself asks of apps. */
    val hasStandardRules: Boolean get() = this == withStandardRules()

    fun withStandardRules(): LastFmPreferences = LastFmPreferences().let { standard ->
        copy(
            minTrackSeconds = standard.minTrackSeconds,
            scrobblePercent = standard.scrobblePercent,
            scrobbleAfterSeconds = standard.scrobbleAfterSeconds,
            scrobbleRule = standard.scrobbleRule,
        )
    }

    fun shows(surface: LastFmSurface): Boolean = surface !in hiddenSurfaces

    /** How long a track must be heard before it scrobbles; null when it is too short to ever count. */
    fun scrobbleTargetMs(durationMs: Long): Long? {
        val minimumMs = minTrackSeconds.coerceAtLeast(MIN_TRACK_SECONDS_FLOOR) * 1_000L
        if (durationMs in 1 until minimumMs) return null
        val timeMs = scrobbleAfterSeconds.coerceAtLeast(1) * 1_000L
        if (durationMs <= 0L) return timeMs
        val percentMs = durationMs * scrobblePercent.coerceIn(1, 100) / 100
        val target = when (scrobbleRule) {
            ScrobbleRule.WHICHEVER_FIRST -> minOf(percentMs, timeMs)
            ScrobbleRule.WHICHEVER_LONGER -> maxOf(percentMs, timeMs)
            ScrobbleRule.PERCENT_ONLY -> percentMs
            ScrobbleRule.TIME_ONLY -> timeMs
        }
        return target.coerceAtMost(durationMs)
    }

    private companion object {
        const val MIN_TRACK_SECONDS_FLOOR = 30
    }
}

@Serializable
enum class ScrobbleRule(val label: String, val description: String) {
    WHICHEVER_FIRST("Either one", "Counts once one of the two limits is reached"),
    WHICHEVER_LONGER("Both", "Counts once both limits are reached"),
    PERCENT_ONLY("Only the share", "Counts by how much of the song you heard"),
    TIME_ONLY("Only the time", "Counts by how long you listened"),
}

/** Places where Last.fm listening data can appear next to this device's own plays. */
@Serializable
enum class LastFmSurface(val label: String, val description: String) {
    HOME_FEED("Last.fm on Home", "Weekly charts, discover and loved rows"),
    MADE_FOR_YOU("Made for you", "Mix your scrobbles into the picks on Home"),
    TOP_ARTISTS("Top artists", "Rank artists by your scrobbles too"),
    YOUR_TASTE("Your taste", "Add your Last.fm genres to the genre cloud"),
    FAVOURITES("Favourites", "Show tracks you loved on Last.fm"),
    MOST_PLAYED("Most played", "Show your Last.fm top tracks"),
    RECENTLY_PLAYED("Recently played", "Show your recent scrobbles"),
    MEMORIES("On this day", "Bring your downloaded scrobble history into Home's memories"),
    LISTENING_HABITS("Listening habits", "Use your scrobble history for time-of-day sorting, Smart Shuffle and auto playlists"),
}

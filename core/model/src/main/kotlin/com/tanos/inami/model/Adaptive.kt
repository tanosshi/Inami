package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class SourceHealthStatus {
    HEALTHY,

    /** Starts after the others and is skipped when they already found an answer. */
    SLOWED,

    /** Left out of lookups until its retry date or until the user turns it back on. */
    OFF,
}

/**
 * How one online source has been doing for this user. [recent] holds the newest outcomes last:
 * `U` useful, `E` empty while another source answered, `F` failed or timed out.
 */
@Serializable
data class SourceHealth(
    val recent: String = "",
    val status: SourceHealthStatus = SourceHealthStatus.HEALTHY,
    val statusSinceMs: Long = 0L,
    val attemptsSinceStatus: Int = 0,
    val usefulSinceStatus: Int = 0,
    /** Answers that came back without usable lyrics since the status was set. */
    val emptySinceStatus: Int = 0,
    val pinned: Boolean = false,
    /** When the pin was set; a pin lapses after three weeks like any other verdict. */
    val pinnedSinceMs: Long = 0L,
    val firstAtMs: Long = 0L,
) {
    val usefulCount: Int get() = recent.count { it == SourceOutcome.USEFUL.code }
    val failedCount: Int get() = recent.count { it == SourceOutcome.FAILED.code }
}

@Serializable
enum class SourceOutcome(val code: Char) {
    USEFUL('U'),
    EMPTY('E'),
    FAILED('F'),
}

object StreamFallbackSource {
    const val AREA = "stream"
    const val ALTERNATE_CLIENT = "Alternate client"
    const val YT_DLP = "yt-dlp"
    const val NEWPIPE = "NewPipe"
    const val SOUNDCLOUD = "SoundCloud"
    const val INVIDIOUS = "Invidious"
    const val YOUTUBE = "YouTube"
}

@Serializable
enum class AdaptiveChangeKind {
    SOURCE_SLOWED,
    SOURCE_OFF,
    SOURCE_RETRY,
    SOURCE_RECOVERED,
    SOURCE_LAPSED,
    TUNING_LAPSED,
    FAST_STREAM_STARTS,
    SUGGESTION_APPLIED,
    STREAM_CACHE_WARMING,
}

/** One thing Inami changed on its own, shown under Settings → Diagnostics → Adapts to you. */
@Serializable
data class AdaptiveChange(
    val id: String,
    val atMs: Long,
    val kind: AdaptiveChangeKind,
    val subject: String,
    val title: String,
    val detail: String,
    val reverted: Boolean = false,
) {
    val revertible: Boolean
        get() = !reverted && kind != AdaptiveChangeKind.SOURCE_RECOVERED &&
            kind != AdaptiveChangeKind.SOURCE_LAPSED && kind != AdaptiveChangeKind.TUNING_LAPSED
}

@Serializable
enum class AdaptiveSuggestionKind {
    BEDTIME_SLEEP_TIMER,
    AUTO_TRANSLATE_LYRICS,
    SKIP_AWARE_RANKING,
    SMART_SHUFFLE,
    WIFI_ONLY_DOWNLOADS,
    AMBIENCE_SOUND,
}

/** A change Inami would make for the user but asks first, because it changes how the app behaves for them. */
@Serializable
data class AdaptiveSuggestion(
    val kind: AdaptiveSuggestionKind,
    val title: String,
    val detail: String,
    val actionLabel: String,
    val value: Int = 0,
)

@Serializable
data class AdaptiveTuning(
    /** Upcoming online songs resolve two seconds in, and after local songs too. */
    val earlyStreamPreload: Boolean = false,
    val earlyStreamPreloadSinceMs: Long = 0L,
    /** On unmetered networks, favourite online songs from slow hours are saved to the stream cache ahead of time. */
    val warmStreamCache: Boolean = false,
    val warmStreamCacheSinceMs: Long = 0L,
)

/** Parts of a day habits are matched in. Night runs 22:00–05:00 and belongs to the day it started on. */
@Serializable
enum class DayPart(val label: String) {
    MORNING("morning"),
    AFTERNOON("afternoon"),
    EVENING("evening"),
    NIGHT("night"),
    ;

    companion object {
        fun ofHour(hour: Int): DayPart = when (hour) {
            in 5..10 -> MORNING
            in 11..16 -> AFTERNOON
            in 17..21 -> EVENING
            else -> NIGHT
        }
    }
}

/**
 * A playlist the user opens on one weekday's [part] and rarely at that time on other days. [hits] of [chances]
 * counts the matching weekdays they had Inami open then; [otherPercent] is how often it opened then on other days.
 */
@Serializable
data class WeeklyHabit(
    val playlistId: Long,
    val name: String,
    /** ISO weekday, 1 = Monday. */
    val weekday: Int,
    val part: DayPart,
    val hits: Int,
    val chances: Int,
    val otherPercent: Int,
) {
    val key: String get() = "habit:$playlistId:$weekday:${part.name}"
}

@Serializable
data class CacheWarmReport(val atMs: Long, val songs: Int, val bytes: Long)

@Serializable
data class AdaptiveState(
    val enabled: Boolean = true,
    val sources: Map<String, SourceHealth> = emptyMap(),
    val changes: List<AdaptiveChange> = emptyList(),
    val suggestions: List<AdaptiveSuggestion> = emptyList(),
    val tuning: AdaptiveTuning = AdaptiveTuning(),
    /** Suggestion or automatic change name → epoch ms until which it is not offered again. */
    val declinedUntil: Map<String, Long> = emptyMap(),
    /** Settings section titles the user opens most, most first. */
    val shortcuts: List<String> = emptyList(),
    val habits: List<WeeklyHabit> = emptyList(),
    /** Habit key → local epoch day it was hidden for ("Not today"). */
    val habitSnoozedOn: Map<String, Long> = emptyMap(),
    /** Hours of the day (0–23) online songs are often slow to start or stall. */
    val roughHours: List<Int> = emptyList(),
    val lastCacheWarm: CacheWarmReport? = null,
    val seenUpToMs: Long = 0L,
    val evaluatedAtMs: Long = 0L,
    /** Bumped when the source-health rules change; verdicts saved under an older rule are dropped on load. */
    val healthVersion: Int = 0,
) {
    val unseenChanges: Int get() = changes.count { !it.reverted && it.atMs > seenUpToMs }

    fun sourcesIn(area: String): Map<String, SourceHealth> =
        sources.filterKeys { it.startsWith("$area:") }.mapKeys { it.key.removePrefix("$area:") }

    companion object {
        /**
         * 2: cut-off and refused lookups no longer count as empty answers.
         * 3: evidence windows were widened for long-term use, so verdicts from the eager rules are void too.
         * 4: verdicts, pins and tunings now lapse after three weeks.
         * 5: verdicts wait for three days of evidence, recover into a clean window and hold a status before
         * changing again, so verdicts and change entries from the flip-flop rules are void too.
         */
        const val HEALTH_VERSION = 5
    }
}

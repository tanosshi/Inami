package com.tanos.inami.data.internal

import com.tanos.inami.model.AdaptiveChange
import com.tanos.inami.model.AdaptiveChangeKind
import com.tanos.inami.model.AdaptiveState
import com.tanos.inami.model.AdaptiveSuggestion
import com.tanos.inami.model.AdaptiveSuggestionKind
import com.tanos.inami.model.AmbienceSound
import com.tanos.inami.model.SourceHealth
import com.tanos.inami.model.SourceHealthStatus
import com.tanos.inami.model.SourceOutcome
import com.tanos.inami.model.StreamFallbackSource
import com.tanos.inami.data.TelemetryHabit
import com.tanos.inami.model.DayPart
import com.tanos.inami.model.WeeklyHabit
import java.text.DateFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Date

internal object AdaptivePolicy {

    const val WINDOW = 40
    const val SLOW_AFTER = 30
    const val OFF_AFTER_SLOWED_ATTEMPTS = 25

    const val STREAM_SLOW_AFTER = 10
    const val STREAM_OFF_AFTER_SLOWED_ATTEMPTS = 12

    const val EMPTY_ANSWERS_BEFORE_OFF = 3
    const val RECOVER_USEFUL_IN_LAST = 20
    const val RECOVER_USEFUL = 3
    const val VERDICT_LIFETIME_MS = 21 * 24 * 60 * 60 * 1000L

    const val MIN_EVIDENCE_MS = 3 * 24 * 60 * 60 * 1000L

    const val STATUS_HOLD_MS = 12 * 60 * 60 * 1000L

    const val OFF_MIN_SLOWED_MS = 2 * 24 * 60 * 60 * 1000L

    const val RECONSIDER_MS = 14 * 24 * 60 * 60 * 1000L
    const val RETRY_AFTER_MS = 7 * 24 * 60 * 60 * 1000L
    const val DECLINE_FOR_MS = 30 * 24 * 60 * 60 * 1000L
    const val MAX_CHANGES = 40
    const val CHANGE_KEEP_MS = 60 * 24 * 60 * 60 * 1000L
    const val SLOW_STREAM_LOADS = 24
    const val SLOW_STREAM_MIN_DAYS = 3
    const val SLOW_STREAM_AVERAGE_MS = 2_500L

    /** Suggestions need a habit, not a session: any suggestion requires [SUGGESTION_MIN_DAYS] days of use. */
    const val SUGGESTION_MIN_DAYS = 6
    const val TRANSLATE_TAPS = 20
    const val SKIP_SAMPLE_MIN = 30
    const val SKIP_SHARE_PERCENT = 20
    const val SHUFFLE_MIN = 25
    const val SHUFFLE_SHARE_PERCENT = 60
    const val DOWNLOAD_FAILURES = 5
    const val AMBIENCE_STARTS = 8
    const val AMBIENCE_SHARE_PERCENT = 60
    const val SHORTCUT_MIN_OPENS = 3
    const val SHORTCUTS = 3
    const val FAST_STREAM_STARTS = "fastStreamStarts"

    fun key(area: String, source: String) = "$area:$source"

    const val TAG_AREA_PREFIX = "tags."

    fun applyRace(
        state: AdaptiveState,
        area: String,
        outcomes: Map<String, SourceOutcome>,
        nowMs: Long,
    ): AdaptiveState {
        val anyUseful = outcomes.values.any { it == SourceOutcome.USEFUL }
        val counted = outcomes.filterValues { it != SourceOutcome.EMPTY || anyUseful }
        if (counted.isEmpty()) return state
        val sources = state.sources.toMutableMap()
        val changes = ArrayList<AdaptiveChange>()
        val slowThreshold = slowAfter(area)
        val offThreshold = offAfterSlowed(area)
        val emptyThreshold = emptyAnswersBeforeOff(area)
        counted.forEach { (source, outcome) ->
            val key = key(area, source)
            val before = sources[key] ?: SourceHealth(statusSinceMs = nowMs)
            val after = step(
                before,
                outcome,
                nowMs,
                canDegrade = { status -> canDegrade(sources, area, key, status) },
                slowAfter = slowThreshold,
                offAfterSlowed = offThreshold,
                emptyAnswersBeforeOff = emptyThreshold,
            )
            sources[key] = after
            if (after.status != before.status) changes += changeFor(area, source, before, after, nowMs)
        }
        return state.copy(sources = sources).withChanges(changes, nowMs)
    }

    fun step(
        health: SourceHealth,
        outcome: SourceOutcome,
        nowMs: Long,
        canDegrade: (SourceHealthStatus) -> Boolean,
        slowAfter: Int = SLOW_AFTER,
        offAfterSlowed: Int = OFF_AFTER_SLOWED_ATTEMPTS,
        emptyAnswersBeforeOff: Int = EMPTY_ANSWERS_BEFORE_OFF,
    ): SourceHealth {
        val recent = (health.recent + outcome.code).takeLast(WINDOW)
        val counted = health.copy(
            recent = recent,
            firstAtMs = if (health.firstAtMs == 0L) nowMs else health.firstAtMs,
            attemptsSinceStatus = health.attemptsSinceStatus + 1,
            usefulSinceStatus = health.usefulSinceStatus + if (outcome == SourceOutcome.USEFUL) 1 else 0,
            emptySinceStatus = health.emptySinceStatus + if (outcome == SourceOutcome.EMPTY) 1 else 0,
        )
        if (health.pinned) return counted.copy(status = SourceHealthStatus.HEALTHY)
        val evidenceReady = nowMs - counted.firstAtMs >= MIN_EVIDENCE_MS
        val holdOver = nowMs - health.statusSinceMs >= STATUS_HOLD_MS
        return when (health.status) {
            SourceHealthStatus.HEALTHY ->
                if (evidenceReady && holdOver && shouldSlow(recent, slowAfter) && !recovering(recent) &&
                    canDegrade(SourceHealthStatus.SLOWED)
                ) {
                    counted.moveTo(SourceHealthStatus.SLOWED, nowMs)
                } else {
                    counted
                }
            SourceHealthStatus.SLOWED -> when {
                holdOver && recovering(recent) ->
                    counted.moveTo(SourceHealthStatus.HEALTHY, nowMs, resetWindow = true)
                holdOver && nowMs - health.statusSinceMs >= OFF_MIN_SLOWED_MS &&
                    counted.attemptsSinceStatus >= offAfterSlowed &&
                    counted.usefulSinceStatus == 0 &&
                    counted.emptySinceStatus >= emptyAnswersBeforeOff &&
                    canDegrade(SourceHealthStatus.OFF) -> counted.moveTo(SourceHealthStatus.OFF, nowMs, resetWindow = true)
                else -> counted
            }
            SourceHealthStatus.OFF -> counted
        }
    }

    private fun recovering(recent: String): Boolean =
        recent.takeLast(RECOVER_USEFUL_IN_LAST).count { it == SourceOutcome.USEFUL.code } >= RECOVER_USEFUL

    fun shouldSlow(recent: String, slowAfter: Int = SLOW_AFTER): Boolean {
        if (recent.length < slowAfter) return false
        val window = recent.takeLast(slowAfter)
        return window.none { it == SourceOutcome.USEFUL.code } ||
            window.count { it == SourceOutcome.FAILED.code } * 10 >= window.length * 6
    }

    /**
     * A source is only slowed or turned off while at least two others in its area still run at full speed. A tag
     * field has two or three sources and gating only drops the source from that one field, so there one other
     * healthy source is enough.
     */
    private fun canDegrade(
        sources: Map<String, SourceHealth>,
        area: String,
        key: String,
        to: SourceHealthStatus,
    ): Boolean {
        val others = sources.filterKeys { it.startsWith("$area:") && it != key }.values
        val healthy = others.count { it.status == SourceHealthStatus.HEALTHY }
        val running = others.count { it.status != SourceHealthStatus.OFF }
        if (area == StreamFallbackSource.AREA) return running >= 1 && healthy >= 1
        if (area.startsWith(TAG_AREA_PREFIX)) return healthy >= 1
        return if (to == SourceHealthStatus.OFF) running >= 2 && healthy >= 1 else healthy >= 2
    }

    private fun SourceHealth.moveTo(status: SourceHealthStatus, nowMs: Long, resetWindow: Boolean = false) =
        copy(
            status = status,
            statusSinceMs = nowMs,
            recent = if (resetWindow) "" else recent,
            attemptsSinceStatus = 0,
            usefulSinceStatus = 0,
            emptySinceStatus = 0,
        )

    private fun changeFor(area: String, source: String, before: SourceHealth, after: SourceHealth, nowMs: Long): AdaptiveChange {
        val what = areaNoun(area)
        val stream = area == StreamFallbackSource.AREA
        val mostlyFailed = after.recent.isNotEmpty() && after.failedCount * 10 >= after.recent.length * 6
        val (kind, title, detail) = when (after.status) {
            SourceHealthStatus.SLOWED -> Triple(
                AdaptiveChangeKind.SOURCE_SLOWED,
                "$source waits its turn",
                when {
                    stream && mostlyFailed ->
                        "Most of its recent plays failed. It now starts 1 s after the other fallbacks and is skipped when one of them plays the song."
                    stream ->
                        "It did not play the song in its last ${slowAfter(area)} tries while another fallback did. It starts 1 s later and is skipped when another one plays the song."
                    mostlyFailed ->
                        "Most of its recent $what lookups failed. It now starts 1.5 s after the other sources and is skipped when they already found $what."
                    else ->
                        "It found nothing in its last ${slowAfter(area)} $what lookups while other sources did. It now starts 1.5 s later and is skipped when they already found $what."
                },
            )
            SourceHealthStatus.OFF -> Triple(
                AdaptiveChangeKind.SOURCE_OFF,
                "$source is off for now",
                if (stream) {
                    "It kept failing after waiting its turn, so plays leave it out. " +
                        "Inami tries it again on ${formatDate(nowMs + RETRY_AFTER_MS)}."
                } else {
                    "It still found nothing after waiting its turn, so $what lookups leave it out. " +
                        "Inami tries it again on ${formatDate(nowMs + RETRY_AFTER_MS)}."
                },
            )
            SourceHealthStatus.HEALTHY -> Triple(
                AdaptiveChangeKind.SOURCE_RECOVERED,
                "$source is back in the race",
                when {
                    before.status == SourceHealthStatus.OFF -> "It was turned back on."
                    stream -> "It played a song again, so it starts with the other fallbacks."
                    else -> "It found $what again, so it starts with the others."
                },
            )
        }
        return AdaptiveChange("${kind.name}:${key(area, source)}:$nowMs", nowMs, kind, key(area, source), title, detail)
    }

    fun slowAfter(area: String): Int = if (area == StreamFallbackSource.AREA) STREAM_SLOW_AFTER else SLOW_AFTER

    fun offAfterSlowed(area: String): Int =
        if (area == StreamFallbackSource.AREA) STREAM_OFF_AFTER_SLOWED_ATTEMPTS else OFF_AFTER_SLOWED_ATTEMPTS

    private fun emptyAnswersBeforeOff(area: String): Int =
        if (area == StreamFallbackSource.AREA) 0 else EMPTY_ANSWERS_BEFORE_OFF

    /** Off sources whose week is up go back in the race, at the back of it. */
    fun retryDue(state: AdaptiveState, nowMs: Long): AdaptiveState {
        val due = state.sources.filter { (_, health) ->
            health.status == SourceHealthStatus.OFF && nowMs - health.statusSinceMs >= RETRY_AFTER_MS
        }
        if (due.isEmpty()) return state
        val sources = state.sources.toMutableMap()
        val changes = due.map { (key, health) ->
            sources[key] = health.copy(recent = "", status = SourceHealthStatus.SLOWED, statusSinceMs = nowMs, attemptsSinceStatus = 0, usefulSinceStatus = 0)
            val name = key.substringAfter(':')
            AdaptiveChange(
                "${AdaptiveChangeKind.SOURCE_RETRY.name}:$key:$nowMs",
                nowMs,
                AdaptiveChangeKind.SOURCE_RETRY,
                key,
                "Trying $name again",
                "A week has passed, so it gets another chance behind the other ${areaNoun(key.substringBefore(':'))} sources.",
            )
        }
        return state.copy(sources = sources).withChanges(changes, nowMs)
    }

    /**
     * Lets every stale decision go: a pin, a slowed/off verdict or a learned tuning older than
     * [VERDICT_LIFETIME_MS] returns to its default and must be earned again from fresh evidence.
     */
    fun lapsed(state: AdaptiveState, nowMs: Long): AdaptiveState {
        val added = ArrayList<AdaptiveChange>()
        var sources = state.sources
        state.sources.forEach { (key, health) ->
            val name = key.substringAfter(':')
            val pin = health.pinned && nowMs - health.pinnedSinceMs >= VERDICT_LIFETIME_MS
            val verdict = !health.pinned && health.status != SourceHealthStatus.HEALTHY &&
                nowMs - health.statusSinceMs >= VERDICT_LIFETIME_MS
            if (!pin && !verdict) return@forEach
            sources = sources + (key to SourceHealth(statusSinceMs = nowMs))
            added += AdaptiveChange(
                "${AdaptiveChangeKind.SOURCE_LAPSED.name}:$key:$nowMs",
                nowMs,
                AdaptiveChangeKind.SOURCE_LAPSED,
                key,
                if (pin) "$name is judged again" else "$name gets a fresh start",
                if (pin) {
                    "It was kept at full speed for three weeks. It now starts with the others and has to earn that again."
                } else {
                    "Its verdict was three weeks old, so it races at full speed again until new lookups say otherwise."
                },
            )
        }
        var tuning = state.tuning
        var declinedUntil = state.declinedUntil
        if (tuning.earlyStreamPreload && nowMs - tuning.earlyStreamPreloadSinceMs >= VERDICT_LIFETIME_MS) {
            tuning = tuning.copy(earlyStreamPreload = false, earlyStreamPreloadSinceMs = 0L)
            declinedUntil = declinedUntil + (FAST_STREAM_STARTS to nowMs + RECONSIDER_MS)
            added += AdaptiveChange(
                "${AdaptiveChangeKind.TUNING_LAPSED.name}:$FAST_STREAM_STARTS:$nowMs",
                nowMs,
                AdaptiveChangeKind.TUNING_LAPSED,
                FAST_STREAM_STARTS,
                "Online songs start as they used to",
                "Three weeks of early loading are up. Inami listens for slow stream starts again before it makes this change once more.",
            )
        }
        if (tuning.warmStreamCache && nowMs - tuning.warmStreamCacheSinceMs >= VERDICT_LIFETIME_MS) {
            tuning = tuning.copy(warmStreamCache = false, warmStreamCacheSinceMs = 0L)
            declinedUntil = declinedUntil + (STREAM_CACHE_WARMING to nowMs + RECONSIDER_MS)
            added += AdaptiveChange(
                "${AdaptiveChangeKind.TUNING_LAPSED.name}:$STREAM_CACHE_WARMING:$nowMs",
                nowMs,
                AdaptiveChangeKind.TUNING_LAPSED,
                STREAM_CACHE_WARMING,
                "Saving for slow hours pauses",
                "Three weeks of saving songs for slow hours are up. Inami watches your slow hours again before it starts saving.",
            )
        }
        if (sources === state.sources && tuning == state.tuning) return state
        val next = state.copy(sources = sources, tuning = tuning, declinedUntil = declinedUntil)
        return if (added.isEmpty()) next else next.withChanges(added, nowMs)
    }

    fun restore(state: AdaptiveState, key: String, keepOn: Boolean, nowMs: Long): AdaptiveState {
        val health = state.sources[key] ?: return state
        val restored = health.copy(
            recent = "",
            firstAtMs = nowMs,
            status = SourceHealthStatus.HEALTHY,
            statusSinceMs = nowMs,
            attemptsSinceStatus = 0,
            usefulSinceStatus = 0,
            pinned = keepOn,
            pinnedSinceMs = if (keepOn) nowMs else 0L,
        )
        val changes = state.changes.map {
            if (it.subject == key && !it.reverted && (it.kind == AdaptiveChangeKind.SOURCE_SLOWED || it.kind == AdaptiveChangeKind.SOURCE_OFF || it.kind == AdaptiveChangeKind.SOURCE_RETRY)) {
                it.copy(reverted = true)
            } else {
                it
            }
        }
        return state.copy(sources = state.sources + (key to restored), changes = changes)
    }

    fun AdaptiveState.withChanges(added: List<AdaptiveChange>, nowMs: Long): AdaptiveState {
        if (added.isEmpty()) return this
        return copy(changes = (added.sortedByDescending { it.atMs } + changes).filter { nowMs - it.atMs < CHANGE_KEEP_MS }.take(MAX_CHANGES))
    }

    fun migratedHealth(state: AdaptiveState, nowMs: Long): AdaptiveState {
        if (state.healthVersion >= AdaptiveState.HEALTH_VERSION) return state
        return state.copy(
            healthVersion = AdaptiveState.HEALTH_VERSION,
            sources = state.sources.mapValues { (_, health) ->
                SourceHealth(pinned = health.pinned, pinnedSinceMs = if (health.pinned) nowMs else 0L)
            },
            changes = state.changes.filterNot { it.kind in SOURCE_STATUS_CHANGES },
        )
    }

    fun declined(state: AdaptiveState, name: String, nowMs: Long): Boolean = (state.declinedUntil[name] ?: 0L) > nowMs

    fun slowStreamStartMs(loads: Long, totalMs: Long, days: Int): Long? =
        if (loads >= SLOW_STREAM_LOADS && days >= SLOW_STREAM_MIN_DAYS && totalMs / loads >= SLOW_STREAM_AVERAGE_MS) {
            totalMs / loads
        } else {
            null
        }

    fun fastStreamChange(averageMs: Long, nowMs: Long) = AdaptiveChange(
        "${AdaptiveChangeKind.FAST_STREAM_STARTS.name}:$nowMs",
        nowMs,
        AdaptiveChangeKind.FAST_STREAM_STARTS,
        FAST_STREAM_STARTS,
        "Online songs load sooner",
        "Online songs took about ${"%.1f".format(averageMs / 1000f)} s to start. Inami now prepares the next online songs " +
            "two seconds into a song instead of ten, also after local songs.",
    )

    data class BedtimeStart(val day: Long, val minutesOfDay: Int)

    private const val BEDTIME_MIN_STARTS = 4
    private const val BEDTIME_MIN_DAYS = 3
    private const val BEDTIME_WINDOW_MINUTES = 90

    /**
     * Minutes of the day around which the user usually starts a sleep timer in the evening or night, or null.
     * Needs [BEDTIME_MIN_STARTS] starts inside one 90-minute window between 20:00 and 04:00, spread over at
     * least [BEDTIME_MIN_DAYS] separate evenings, and that window must hold most evening starts.
     */
    fun bedtimeMinutes(starts: List<BedtimeStart>): Int? {
        val evening = starts.mapNotNull { start ->
            val afterMidnight = start.minutesOfDay < 12 * 60
            val minutes = if (afterMidnight) start.minutesOfDay + 24 * 60 else start.minutesOfDay
            if (minutes !in 20 * 60..28 * 60) null else BedtimeStart(if (afterMidnight) start.day - 1 else start.day, minutes)
        }.sortedBy { it.minutesOfDay }
        if (evening.size < BEDTIME_MIN_STARTS) return null
        var best: List<BedtimeStart> = emptyList()
        evening.forEachIndexed { index, start ->
            val window = evening.drop(index).takeWhile { it.minutesOfDay - start.minutesOfDay <= BEDTIME_WINDOW_MINUTES }
            if (window.size > best.size) best = window
        }
        if (best.size < BEDTIME_MIN_STARTS || best.map { it.day }.distinct().size < BEDTIME_MIN_DAYS) return null
        if (best.size * 10 < evening.size * 6) return null
        val median = best[best.size / 2].minutesOfDay
        return ((median + 7) / 15 * 15) % (24 * 60)
    }

    fun bedtimeSuggestion(minutes: Int) = AdaptiveSuggestion(
        kind = AdaptiveSuggestionKind.BEDTIME_SLEEP_TIMER,
        title = "Sleep timer at bedtime",
        detail = "You often start a sleep timer around ${clock(minutes)}. Inami can start one for you when music is still playing then.",
        actionLabel = "Turn on",
        value = minutes,
    )

    fun translateSuggestion(taps: Long) = AdaptiveSuggestion(
        kind = AdaptiveSuggestionKind.AUTO_TRANSLATE_LYRICS,
        title = "Translate lyrics for you",
        detail = "You translated lyrics $taps times in the last two weeks. Inami can show translations as soon as lyrics open.",
        actionLabel = "Translate automatically",
    )

    /** At least [SKIP_SAMPLE_MIN] ended listens, of which [SKIP_SHARE_PERCENT] % or more were skipped inside 15 s. */
    fun skipAwareSuggestion(skips: Long, fullPlays: Long): AdaptiveSuggestion? {
        val listens = skips + fullPlays
        if (skips < SKIP_SAMPLE_MIN || listens <= 0L) return null
        val percent = skips * 100 / listens
        if (percent < SKIP_SHARE_PERCENT) return null
        return AdaptiveSuggestion(
            kind = AdaptiveSuggestionKind.SKIP_AWARE_RANKING,
            title = "Rank skipped songs lower",
            detail = "You skipped $percent% of songs in their first 15 seconds over the last two weeks. " +
                "Songs you skip early can rank lower in Most played, Usually played now, Smart Shuffle and auto playlists.",
            actionLabel = "Turn on",
        )
    }

    /** Shuffle was turned on in [SHUFFLE_SHARE_PERCENT] % of at least [SHUFFLE_MIN] mode changes. */
    fun smartShuffleSuggestion(shuffleOns: Long, modeChanges: Long): AdaptiveSuggestion? {
        if (shuffleOns < SHUFFLE_MIN || modeChanges <= 0L) return null
        if (shuffleOns * 100 < modeChanges * SHUFFLE_SHARE_PERCENT) return null
        return AdaptiveSuggestion(
            kind = AdaptiveSuggestionKind.SMART_SHUFFLE,
            title = "Shuffle songs that fit",
            detail = "You turn shuffle on ${shuffleOns * 100 / modeChanges}% of the times you change the player mode. " +
                "Smart Shuffle orders the queue by genre, energy and how often you play a song instead of fully at random.",
            actionLabel = "Use Smart Shuffle",
        )
    }

    /** Downloads failed [DOWNLOAD_FAILURES] times or more in the window, after at least one attempt. */
    fun wifiOnlySuggestion(failures: Long, starts: Long): AdaptiveSuggestion? {
        if (failures < DOWNLOAD_FAILURES || starts <= 0L) return null
        return AdaptiveSuggestion(
            kind = AdaptiveSuggestionKind.WIFI_ONLY_DOWNLOADS,
            title = "Download on Wi-Fi only",
            detail = "$failures downloads failed in the last two weeks. Limiting downloads to Wi-Fi keeps them " +
                "from breaking on mobile data.",
            actionLabel = "Limit to Wi-Fi",
        )
    }

    /** One ambience sound started on at least [AMBIENCE_STARTS] of the last two weeks' sessions, and most of them. */
    fun ambienceSuggestion(current: AmbienceSound, starts: Map<String, Long>): AdaptiveSuggestion? {
        val ranked = starts.mapNotNull { (name, count) ->
            AmbienceSound.entries.firstOrNull { it.name == name }?.let { it to count }
        }.sortedByDescending { it.second }
        val total = ranked.sumOf { it.second }
        val (top, count) = ranked.firstOrNull() ?: return null
        if (top == current || total <= 0L || count < AMBIENCE_STARTS) return null
        if (count * 100 < total * AMBIENCE_SHARE_PERCENT) return null
        return AdaptiveSuggestion(
            kind = AdaptiveSuggestionKind.AMBIENCE_SOUND,
            title = "Start with ${top.label.lowercase()}",
            detail = "You started ${top.label.lowercase()} in $count of your last $total ambience sessions. " +
                "Inami can make it the sound ambience opens with.",
            actionLabel = "Make it the default",
            value = top.ordinal,
        )
    }

    fun appliedChange(suggestion: AdaptiveSuggestion, nowMs: Long) = AdaptiveChange(
        "${AdaptiveChangeKind.SUGGESTION_APPLIED.name}:${suggestion.kind.name}:$nowMs",
        nowMs,
        AdaptiveChangeKind.SUGGESTION_APPLIED,
        suggestion.kind.name,
        when (suggestion.kind) {
            AdaptiveSuggestionKind.BEDTIME_SLEEP_TIMER -> "Bedtime sleep timer on"
            AdaptiveSuggestionKind.AUTO_TRANSLATE_LYRICS -> "Lyrics translate automatically"
            AdaptiveSuggestionKind.SKIP_AWARE_RANKING -> "Skip-aware ranking on"
            AdaptiveSuggestionKind.SMART_SHUFFLE -> "Smart shuffle on"
            AdaptiveSuggestionKind.WIFI_ONLY_DOWNLOADS -> "Downloads wait for Wi-Fi"
            AdaptiveSuggestionKind.AMBIENCE_SOUND -> "${ambienceLabel(suggestion.value)} is your default"
        },
        when (suggestion.kind) {
            AdaptiveSuggestionKind.BEDTIME_SLEEP_TIMER -> "A sleep timer starts around ${clock(suggestion.value)} when music is still playing."
            AdaptiveSuggestionKind.AUTO_TRANSLATE_LYRICS -> "Translations show as soon as lyrics open."
            AdaptiveSuggestionKind.SKIP_AWARE_RANKING -> "Songs you skip early rank lower in Most played, Usually played now, Smart Shuffle and auto playlists."
            AdaptiveSuggestionKind.SMART_SHUFFLE -> "Shuffling now orders songs that fit together."
            AdaptiveSuggestionKind.WIFI_ONLY_DOWNLOADS -> "Downloads only start on unmetered networks."
            AdaptiveSuggestionKind.AMBIENCE_SOUND -> "Ambience opens with ${ambienceLabel(suggestion.value).lowercase()}."
        },
    )

    private fun ambienceLabel(value: Int): String = AmbienceSound.entries.getOrNull(value)?.label ?: "Ambience"

    /** Settings section titles by opens, at least [SHORTCUT_MIN_OPENS] each; the screen drops titles it no longer has. */
    fun shortcuts(opens: Map<String, Long>): List<String> =
        opens.filterValues { it >= SHORTCUT_MIN_OPENS }
            .entries.sortedByDescending { it.value }
            .take(SHORTCUTS + 2)
            .map { it.key }

    const val HABIT_WEEKS = 12
    const val HABIT_MIN_HITS = 4
    const val HABIT_MIN_RATE_PERCENT = 70
    const val HABIT_MAX_OTHER_PERCENT = 15
    const val HABIT_MIN_OTHER_CHANCES = 8
    const val HABIT_MAX_DAILY_PERCENT = 35
    const val HABIT_STOP_MS = 90 * 24 * 60 * 60 * 1000L

    data class HabitSlot(val day: Long, val part: DayPart)

    fun slotOf(epochDay: Long, hour: Int): HabitSlot =
        if (hour < 5) HabitSlot(epochDay - 1, DayPart.NIGHT) else HabitSlot(epochDay, DayPart.ofHour(hour))

    fun weekdayOf(epochDay: Long): Int = LocalDate.ofEpochDay(epochDay).dayOfWeek.value

    data class HabitCandidate(
        val playlistId: Long,
        val weekday: Int,
        val part: DayPart,
        val hits: Int,
        val chances: Int,
        val otherPercent: Int,
    )

    /**
     * Playlists that belong to one weekday's part of the day, judged over the last [HABIT_WEEKS] full weeks before
     * [today]. A slot the user had Inami open in is a chance; a playlist qualifies only when it opened on at least
     * [HABIT_MIN_HITS] of those weekdays, on [HABIT_MIN_RATE_PERCENT] % of them, including one of the last two,
     * while opening at that time on other days at most [HABIT_MAX_OTHER_PERCENT] % of the time (with enough other
     * days to tell) and on at most [HABIT_MAX_DAILY_PERCENT] % of all days. An everyday playlist never qualifies.
     */
    fun weeklyHabits(rows: List<TelemetryHabit>, today: Long): List<HabitCandidate> {
        val since = today - HABIT_WEEKS * 7
        val slotted = rows.filter { it.count > 0 }
            .map { slotOf(it.epochDay, it.hour) to it }
            .filter { (slot, _) -> slot.day in since until today }
        val observed = slotted.mapTo(HashSet()) { it.first }
        val observedDays = observed.mapTo(HashSet()) { it.day }.size
        if (observedDays == 0) return emptyList()
        val weekdayByDay = observed.mapTo(HashSet()) { it.day }.associateWith(::weekdayOf)
        val observedByPart = observed.groupBy { it.part }
        val opensByPlaylist = slotted.filter { it.second.category == "playlistOpen" }
            .groupBy({ it.second.key }, { it.first })
            .mapValues { it.value.toSet() }

        val candidates = opensByPlaylist.flatMap { (key, hitSlots) ->
            val playlistId = key.toLongOrNull() ?: return@flatMap emptyList()
            val openDays = hitSlots.mapTo(HashSet()) { it.day }.size
            if (openDays * 100 > observedDays * HABIT_MAX_DAILY_PERCENT) return@flatMap emptyList()
            DayPart.entries.flatMap { part ->
                val inPart = observedByPart[part].orEmpty()
                (1..7).mapNotNull { weekday ->
                    val (chances, other) = inPart.partition { weekdayByDay.getValue(it.day) == weekday }
                        .let { (same, rest) -> same.sortedByDescending { it.day } to rest }
                    val hits = chances.count { it in hitSlots }
                    val otherHits = other.count { it in hitSlots }
                    val qualifies = hits >= HABIT_MIN_HITS &&
                        hits * 100 >= chances.size * HABIT_MIN_RATE_PERCENT &&
                        chances.take(2).any { it in hitSlots } &&
                        other.size >= HABIT_MIN_OTHER_CHANCES &&
                        otherHits * 100 <= other.size * HABIT_MAX_OTHER_PERCENT
                    if (!qualifies) null else HabitCandidate(
                        playlistId, weekday, part, hits, chances.size, otherHits * 100 / other.size,
                    )
                }
            }
        }
        return candidates
            .groupBy { it.weekday to it.part }
            .mapNotNull { (_, sameSlot) -> sameSlot.maxWithOrNull(compareBy({ it.hits * 100 / it.chances }, { it.hits })) }
            .sortedWith(compareBy({ it.weekday }, { it.part.ordinal }))
    }

    fun habitFor(habits: List<WeeklyHabit>, now: LocalDateTime): WeeklyHabit? {
        val slot = slotOf(now.toLocalDate().toEpochDay(), now.hour)
        val weekday = weekdayOf(slot.day)
        return habits.firstOrNull { it.weekday == weekday && it.part == slot.part }
    }

    fun weekdayName(weekday: Int): String =
        java.time.DayOfWeek.of(weekday).getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())

    const val ROUGH_MIN_LOADS = 8
    const val ROUGH_MIN_DAYS = 3
    const val ROUGH_MIN_STALLS = 8
    const val WARM_SONGS = 30
    const val WARM_BUDGET_BYTES = 200L * 1024L * 1024L
    const val STREAM_CACHE_WARMING = "streamCacheWarming"

    data class HourSample(val day: Long, val hour: Int, val count: Int, val valueMs: Long)

    /**
     * Hours online songs are often slow: on at least [ROUGH_MIN_DAYS] days, either [ROUGH_MIN_LOADS]+ noticeable
     * starts averaging 2.5 s and 1.5× the usual, or [ROUGH_MIN_STALLS]+ mid-song stalls.
     */
    fun roughHours(loads: List<HourSample>, stalls: List<HourSample>): List<Int> {
        val totalLoads = loads.sumOf { it.count }
        val usual = if (totalLoads == 0) 0L else loads.sumOf { it.valueMs } / totalLoads
        val slowStarts = loads.groupBy { it.hour }.filter { (_, samples) ->
            val count = samples.sumOf { it.count }
            val average = if (count == 0) 0L else samples.sumOf { it.valueMs } / count
            count >= ROUGH_MIN_LOADS && samples.map { it.day }.distinct().size >= ROUGH_MIN_DAYS &&
                average >= SLOW_STREAM_AVERAGE_MS && average * 2 >= usual * 3
        }.keys
        val stallHours = stalls.groupBy { it.hour }.filter { (_, samples) ->
            samples.sumOf { it.count } >= ROUGH_MIN_STALLS && samples.map { it.day }.distinct().size >= ROUGH_MIN_DAYS
        }.keys
        return (slowStarts + stallHours).sorted()
    }

    fun warmPicks(plays: List<Pair<Long, Int>>, roughHours: List<Int>, limit: Int = WARM_SONGS): List<Long> {
        if (roughHours.isEmpty()) return emptyList()
        fun near(hour: Int) = roughHours.any { rough -> ((hour - rough + 24) % 24).let { it <= 1 || it == 23 } }
        return plays.filter { (_, hour) -> near(hour) }
            .groupingBy { it.first }.eachCount()
            .entries.sortedByDescending { it.value }
            .take(limit)
            .map { it.key }
    }

    /** Milliseconds until an hour before the next slow hour, at least 15 minutes away. */
    fun nextWarmDelayMs(now: LocalDateTime, roughHours: List<Int>): Long {
        val minimum = java.time.Duration.ofMinutes(15)
        val target = roughHours.flatMap { hour ->
            listOf(0L, 1L).map { days -> now.toLocalDate().plusDays(days).atTime(hour, 0).minusHours(1) }
        }.filter { java.time.Duration.between(now, it) >= minimum }.minOrNull() ?: now.plusHours(12)
        return java.time.Duration.between(now, target).toMillis()
    }

    fun warmingChange(roughHours: List<Int>, nowMs: Long) = AdaptiveChange(
        "${AdaptiveChangeKind.STREAM_CACHE_WARMING.name}:$nowMs",
        nowMs,
        AdaptiveChangeKind.STREAM_CACHE_WARMING,
        STREAM_CACHE_WARMING,
        "Ready for slow hours",
        "Online songs are often slow around ${roughHours.joinToString { clock(it * 60) }}. On Wi-Fi, Inami now saves " +
            "the online songs you finish most at those times, so they start right away then.",
    )

    fun clock(minutes: Int): String = "%02d:%02d".format(minutes / 60 % 24, minutes % 60)

    private val SOURCE_STATUS_CHANGES = setOf(
        AdaptiveChangeKind.SOURCE_SLOWED,
        AdaptiveChangeKind.SOURCE_OFF,
        AdaptiveChangeKind.SOURCE_RETRY,
        AdaptiveChangeKind.SOURCE_RECOVERED,
    )

    private fun areaNoun(area: String) = when (area) {
        StreamFallbackSource.AREA -> "stream"
        "lyrics" -> "lyrics"
        "covers" -> "covers"
        "comments" -> "comments"
        "search" -> "search results"
        "tags.identity" -> "song identification"
        "tags.genres" -> "genre"
        "tags.dates" -> "release date"
        else -> area
    }

    private fun formatDate(epochMs: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(epochMs))
}

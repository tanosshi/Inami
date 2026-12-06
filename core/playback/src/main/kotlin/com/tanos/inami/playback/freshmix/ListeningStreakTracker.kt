package com.tanos.inami.playback.freshmix

import kotlin.math.min

/**
 * Turns media-item transitions into the only boredom input: early forward skips inside a sliding window.
 * Main thread only; times are elapsed-realtime milliseconds.
 */
internal class ListeningStreakTracker(
    private val skipWindowMs: Long = SKIP_WINDOW_MS,
    private val graceSkips: Int = GRACE_SKIPS,
    private val rageSkips: Int = RAGE_SKIPS,
    private val rageWindowMs: Long = RAGE_WINDOW_MS,
    private val cooldownMs: Long = COOLDOWN_MS,
) {
    enum class Transition {
        /** The previous track finished on its own. */
        COMPLETED,

        /** The same track started again (repeat one). */
        REPEAT,

        /** The user moved forward in play order: next, the notification or a headset button. */
        FORWARD_SKIP,

        /** Back, or a jump to another queue entry: the user is steering, not bored. */
        JUMP,
    }

    data class Streak(
        val kind: Transition,
        val skipsInWindow: Int,
        val spanMs: Long,
        val sameTrackRepeats: Int,
        val rage: Boolean,
        val canOffer: Boolean,
    )

    private var playing = false
    private var playingSinceMs = -1L
    private var playedMs = 0L
    private var repeats = 0
    private var forgivenSkipsLeft = graceSkips
    private var quietUntilMs = Long.MIN_VALUE
    private var itemDurationMs = 0L
    private var suppressNext = false

    /** Skips that count toward the window, oldest first. */
    private val countedSkips = ArrayDeque<Long>()

    /** Every early skip, forgiven or not, so a rage run still counts. */
    private val recentSkips = ArrayDeque<Long>()

    fun onIsPlayingChanged(isPlaying: Boolean, nowMs: Long) {
        if (isPlaying == playing) return
        if (isPlaying) {
            playingSinceMs = nowMs
        } else if (playingSinceMs >= 0) {
            playedMs += nowMs - playingSinceMs
            playingSinceMs = -1L
        }
        playing = isPlaying
    }

    /** Length of the track that is playing; 0 before the media resolves. */
    fun onDurationChanged(durationMs: Long) {
        if (durationMs > 0) itemDurationMs = durationMs
    }

    /** An internal queue move (recycling, fallback swap): not counted and not charged to the grace. */
    fun suppressNextTransition() {
        suppressNext = true
    }

    /** A new queue: whatever the user was tired of is gone. */
    fun reset(nowMs: Long) {
        repeats = 0
        forgivenSkipsLeft = graceSkips
        countedSkips.clear()
        recentSkips.clear()
        playedMs = 0L
        playingSinceMs = if (playing) nowMs else -1L
        itemDurationMs = 0L
    }

    /** Starts over after an offer so the same streak never asks twice, and stays quiet for a while. */
    fun markOffered(nowMs: Long) {
        repeats = 0
        countedSkips.clear()
        recentSkips.clear()
        forgivenSkipsLeft = 1
        quietUntilMs = nowMs + cooldownMs
    }

    fun onTransition(kind: Transition, nowMs: Long, consumesGrace: Boolean = true): Streak {
        val played = playedMs + if (playing && playingSinceMs >= 0) nowMs - playingSinceMs else 0L
        if (suppressNext) {
            suppressNext = false
            finishItem(nowMs)
            return Streak(kind, countedSkips.size, spanMs(), repeats, rage = false, canOffer = nowMs >= quietUntilMs)
        }
        when (kind) {
            Transition.COMPLETED -> {
                repeats = 0
                countedSkips.clear()
                recentSkips.clear()
            }
            Transition.REPEAT -> repeats++
            Transition.FORWARD_SKIP -> {
                repeats = 0
                if (played < earlySkipBudgetMs()) {
                    recentSkips.addLast(nowMs)
                    if (consumesGrace && forgivenSkipsLeft > 0) {
                        forgivenSkipsLeft--
                    } else {
                        countedSkips.addLast(nowMs)
                    }
                } else {
                    countedSkips.clear()
                    recentSkips.clear()
                }
            }
            Transition.JUMP -> {
                repeats = 0
                countedSkips.clear()
                recentSkips.clear()
            }
        }
        finishItem(nowMs)
        prune(nowMs)
        return Streak(
            kind = kind,
            skipsInWindow = countedSkips.size,
            spanMs = spanMs(),
            sameTrackRepeats = repeats,
            rage = isRage(nowMs),
            canOffer = nowMs >= quietUntilMs,
        )
    }

    private fun finishItem(nowMs: Long) {
        playedMs = 0L
        playingSinceMs = if (playing) nowMs else -1L
        itemDurationMs = 0L
    }

    private fun prune(nowMs: Long) {
        while (countedSkips.isNotEmpty() && nowMs - countedSkips.first() > skipWindowMs) countedSkips.removeFirst()
        while (recentSkips.isNotEmpty() && nowMs - recentSkips.first() > rageWindowMs) recentSkips.removeFirst()
    }

    private fun spanMs(): Long =
        if (countedSkips.size >= 2) countedSkips.last() - countedSkips.first() else 0L

    private fun isRage(nowMs: Long): Boolean =
        recentSkips.size >= rageSkips && nowMs - recentSkips.first() <= rageWindowMs

    /** A short interlude gets a short budget; an unresolved stream falls back to the flat minimum. */
    private fun earlySkipBudgetMs(): Long =
        if (itemDurationMs <= 0L) FALLBACK_EARLY_SKIP_MS
        else min(MAX_EARLY_SKIP_MS, (itemDurationMs * EARLY_SKIP_FRACTION).toLong())

    companion object {
        const val SKIP_WINDOW_MS = 60_000L
        const val GRACE_SKIPS = 3
        const val RAGE_SKIPS = 5
        const val RAGE_WINDOW_MS = 10_000L
        const val COOLDOWN_MS = 30 * 60_000L
        const val FALLBACK_EARLY_SKIP_MS = 15_000L
        const val MAX_EARLY_SKIP_MS = 20_000L
        const val EARLY_SKIP_FRACTION = 0.15
    }
}

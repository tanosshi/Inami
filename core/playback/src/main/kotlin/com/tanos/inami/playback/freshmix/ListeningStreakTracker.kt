package com.tanos.inami.playback.freshmix

/**
 * Counts what the boredom check reads: early forward skips in a row, loops of the same track and how
 * long a deliberate pause lasted. Main thread only; times are elapsed-realtime milliseconds.
 */
internal class ListeningStreakTracker(
    private val earlySkipMs: Long = EARLY_SKIP_MS,
    private val cooldownMs: Long = COOLDOWN_MS,
) {
    enum class Transition {
        /** The previous track finished on its own. */
        COMPLETED,

        /** The same track started again (repeat one). */
        REPEAT,

        /** The user moved to the next track in play order. */
        FORWARD_SKIP,

        /** Back, or a jump to another queue entry: the user is steering, not bored. */
        JUMP,
    }

    data class Streak(val skipsInRow: Int, val sameTrackRepeats: Int, val pausedMs: Long)

    private var playing = false
    private var playingSinceMs = -1L
    private var playedMs = 0L
    private var skipsInRow = 0
    private var repeats = 0
    private var pausedAtMs = -1L
    private var quietUntilMs = Long.MIN_VALUE

    fun onTransition(kind: Transition, nowMs: Long): Streak? {
        val played = playedMs + if (playing && playingSinceMs >= 0) nowMs - playingSinceMs else 0L
        when (kind) {
            Transition.COMPLETED -> {
                skipsInRow = 0
                repeats = 0
            }
            Transition.REPEAT -> {
                skipsInRow = 0
                repeats++
            }
            Transition.FORWARD_SKIP -> {
                skipsInRow = if (played < earlySkipMs) skipsInRow + 1 else 0
                repeats = 0
            }
            Transition.JUMP -> {
                skipsInRow = 0
                repeats = 0
            }
        }
        playedMs = 0L
        playingSinceMs = if (playing) nowMs else -1L
        return streak(nowMs, pausedMs = 0L)
    }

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

    /**
     * [deliberate] is false for pauses the user didn't choose (a call took audio focus), which never
     * count as a break.
     */
    fun onPlayWhenReadyChanged(playWhenReady: Boolean, deliberate: Boolean, nowMs: Long): Streak? {
        if (!playWhenReady) {
            pausedAtMs = if (deliberate) nowMs else -1L
            return null
        }
        val pausedMs = if (pausedAtMs >= 0) nowMs - pausedAtMs else 0L
        pausedAtMs = -1L
        return streak(nowMs, pausedMs)
    }

    /** A new queue: whatever the user was tired of is gone. */
    fun reset(nowMs: Long) {
        skipsInRow = 0
        repeats = 0
        pausedAtMs = -1L
        playedMs = 0L
        playingSinceMs = if (playing) nowMs else -1L
    }

    /** Starts over after an offer so the same streak never asks twice, and stays quiet for a while. */
    fun markOffered(nowMs: Long) {
        skipsInRow = 0
        repeats = 0
        pausedAtMs = -1L
        quietUntilMs = nowMs + cooldownMs
    }

    private fun streak(nowMs: Long, pausedMs: Long): Streak? =
        if (nowMs < quietUntilMs) null else Streak(skipsInRow, repeats, pausedMs)

    companion object {
        const val EARLY_SKIP_MS = 30_000L
        const val COOLDOWN_MS = 15 * 60_000L
    }
}

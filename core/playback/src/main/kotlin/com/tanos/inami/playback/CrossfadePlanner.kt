package com.tanos.inami.playback

import com.tanos.inami.data.analysis.AudioIndexProbe
import com.tanos.inami.data.analysis.SongAnalysis
import kotlin.math.abs
import kotlin.math.log10

internal data class CrossfadePlan(
    val fadeMs: Long,
    val startRemainingMs: Long,
    val incomingStartMs: Long,
    val reason: String,
)

/**
 * Shapes a crossfade from the audio index's fine levels of a song's ending and the next song's opening:
 * - the fade finishes where the outgoing song's sound actually stops, so trailing silence is never faded across;
 * - an ending that already fades out gets a longer, matching fade; an abrupt loud ending gets a short one, so two
 *   full-volume songs are not smeared into each other;
 * - silence at the start of the next song is skipped.
 * Returns null whenever the measurements cannot be trusted, and the caller keeps its fixed crossfade.
 */
internal object CrossfadePlanner {
    private const val BLOCK_MS = AudioIndexProbe.EDGE_BLOCK_MS
    private const val DURATION_TOLERANCE_MS = 2_000L
    private const val SILENCE_BELOW_SONG_DB = 30.0
    private const val SILENCE_FLOOR_DBFS = -60.0
    private const val ENDING_SPAN_MS = 2_000L
    private const val BODY_FROM_END_MS = 14_000L
    private const val BODY_TO_END_MS = 6_000L
    private const val NATURAL_FADE_DROP_DB = 9.0
    private const val ABRUPT_DROP_DB = 3.0
    private const val ABRUPT_LOUD_WITHIN_DB = 6.0
    private const val FADE_REGION_DROP_DB = 3.0
    private const val MAX_NATURAL_FADE_MS = 12_000L
    private const val MIN_ABRUPT_FADE_MS = 1_500L
    private const val MIN_SKIPPED_INTRO_MS = 500L
    private const val MAX_SKIPPED_INTRO_MS = 8_000L
    private const val INTRO_SKIP_MARGIN_MS = 100L

    fun plan(
        outgoing: SongAnalysis?,
        incoming: SongAnalysis?,
        outgoingDurationMs: Long,
        incomingDurationMs: Long,
        userFadeMs: Long,
    ): CrossfadePlan? {
        if (outgoing == null || !outgoing.isCurrent) return null
        val outro = outgoing.outro ?: return null
        val loudness = outgoing.loudnessDbfs ?: return null
        if (outgoingDurationMs <= 0L || abs(outgoing.durationMs - outgoingDurationMs) > DURATION_TOLERANCE_MS) return null
        val levels = DoubleArray(outro.size) { decibels(outro[it]) }
        val threshold = maxOf(loudness - SILENCE_BELOW_SONG_DB, SILENCE_FLOOR_DBFS)
        val lastSound = levels.indexOfLast { it > threshold }
        if (lastSound < 0) return null
        val musicEndMs = (outgoing.outroStartMs + (lastSound + 1) * BLOCK_MS).coerceAtMost(outgoingDurationMs)
        val trailingSilenceMs = outgoingDurationMs - musicEndMs

        val endBlock = lastSound + 1
        val ending = levels.slice(blocksBefore(endBlock, ENDING_SPAN_MS) until endBlock).average()
        val body = levels.slice(blocksBefore(endBlock, BODY_FROM_END_MS) until blocksBefore(endBlock, BODY_TO_END_MS))
            .maxOrNull()
        val drop = body?.let { it - ending }
        val (fadeMs, shape) = when {
            drop != null && drop >= NATURAL_FADE_DROP_DB -> {
                val fadeStart = (blocksBefore(endBlock, BODY_FROM_END_MS) until endBlock)
                    .firstOrNull { index -> index > 0 && levels[index] < body - FADE_REGION_DROP_DB && levels.drop(index).take(4).all { it < body - FADE_REGION_DROP_DB } }
                val regionMs = fadeStart?.let { (endBlock - it) * BLOCK_MS } ?: userFadeMs
                regionMs.coerceIn(userFadeMs, maxOf(userFadeMs, MAX_NATURAL_FADE_MS)) to "fades out"
            }
            drop != null && drop <= ABRUPT_DROP_DB && ending >= loudness - ABRUPT_LOUD_WITHIN_DB ->
                (userFadeMs / 2).coerceIn(minOf(MIN_ABRUPT_FADE_MS, userFadeMs), userFadeMs) to "abrupt ending"
            else -> userFadeMs to "steady ending"
        }
        val maxStart = minOf(outgoingDurationMs / 2, AudioIndexProbe.OUTRO_EDGE_MS)
        val startRemainingMs = (trailingSilenceMs + fadeMs).coerceAtMost(maxStart)
        if (startRemainingMs <= 0L) return null

        return CrossfadePlan(
            fadeMs = minOf(fadeMs, startRemainingMs),
            startRemainingMs = startRemainingMs,
            incomingStartMs = incomingStart(incoming, incomingDurationMs),
            reason = "$shape, ${trailingSilenceMs}ms silence",
        )
    }

    private fun incomingStart(incoming: SongAnalysis?, incomingDurationMs: Long): Long {
        if (incoming == null || !incoming.isCurrent) return 0L
        val intro = incoming.intro ?: return 0L
        val loudness = incoming.loudnessDbfs ?: return 0L
        if (incomingDurationMs > 0L && abs(incoming.durationMs - incomingDurationMs) > DURATION_TOLERANCE_MS) return 0L
        val threshold = maxOf(loudness - SILENCE_BELOW_SONG_DB, SILENCE_FLOOR_DBFS)
        val firstSound = intro.indexOfFirst { decibels(it) > threshold }
        if (firstSound <= 0) return 0L
        val silenceMs = firstSound * BLOCK_MS
        if (silenceMs < MIN_SKIPPED_INTRO_MS) return 0L
        return (silenceMs - INTRO_SKIP_MARGIN_MS).coerceAtMost(MAX_SKIPPED_INTRO_MS)
    }

    private fun blocksBefore(endBlock: Int, spanMs: Long): Int = (endBlock - (spanMs / BLOCK_MS).toInt()).coerceAtLeast(0)

    private fun decibels(rms: Float): Double = 20.0 * log10(rms.toDouble().coerceAtLeast(1e-6))
}

package com.tanos.inami.data.metadata

import kotlin.math.abs
import kotlin.math.roundToLong

private val VERSION_MARKER = Regex(
    "\\b(" +
        "sped(?:[\\s-]*up)?|spedup|speed(?:[\\s-]*(?:up|down))?|speedup|" +
        "slow(?:ed)?(?:[\\s-]*down)?|" +
        "night[\\s-]*core|day[\\s-]*core|" +
        "reverb(?:ed)?|pitch(?:ed)?(?:[\\s-]*(?:up|down))?|" +
        "chopped(?:[\\s-]*(?:and|&)[\\s-]*screwed)?|screwed|" +
        "faster|slower|tempo|" +
        "\\d+(?:[.,]\\d+)?x|x\\d+(?:[.,]\\d+)?" +
        ")\\b",
    RegexOption.IGNORE_CASE,
)
private val LRC_TIMESTAMP = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
private val WORD_TIMESTAMP = Regex("<(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?>")

fun isSpeedVariant(title: String): Boolean = VERSION_MARKER.containsMatchIn(title)

fun normalVersionTitle(title: String): String = title
    .replace(VERSION_MARKER, " ")
    .replace(Regex("[()\\[\\]{}]"), " ")
    .replace(Regex("\\s*[+&]\\s*$"), "")
    .replace(Regex("\\s*[-–—|]+\\s*$"), "")
    .replace(Regex("\\s{2,}"), " ")
    .trim()

internal fun lastLyricsTimestampMs(lyrics: String): Long? = LRC_TIMESTAMP.findAll(lyrics)
    .map { it.toTimestampMs() }
    .maxOrNull()

/** Adjusts online LRC timing only. Callers must never pass local lyrics here. */
internal fun adjustOnlineLyrics(
    lyrics: String,
    playbackDurationMs: Long?,
    referenceDurationMs: Long?,
    fetchedTitle: String?,
    uncertainNormalTitleDelay: Boolean,
): String {
    if (LRC_TIMESTAMP.find(lyrics) == null) return lyrics
    val playback = playbackDurationMs?.takeIf { it > 0L }
    val reference = referenceDurationMs?.takeIf { it > 0L }

    if (playback != null && reference != null) {
        if (abs(playback - reference) <= DURATION_TOLERANCE_MS) return lyrics
        val ratio = playback.toDouble() / reference.toDouble()
        if (ratio in MIN_REASONABLE_RATIO..MAX_REASONABLE_RATIO) {
            return rewriteTimestamps(lyrics) { (it * ratio).roundToLong() }
        }
    }

    if (uncertainNormalTitleDelay && !isSpeedVariant(fetchedTitle.orEmpty())) {
        return rewriteTimestamps(lyrics) { it + FALLBACK_DELAY_MS }
    }
    return lyrics
}

private fun rewriteTimestamps(lyrics: String, transform: (Long) -> Long): String = WORD_TIMESTAMP.replace(
    LRC_TIMESTAMP.replace(lyrics) { match -> formatTimestamp(transform(match.toTimestampMs()).coerceAtLeast(0L), '[', ']') },
) { match -> formatTimestamp(transform(match.toTimestampMs()).coerceAtLeast(0L), '<', '>') }

private fun MatchResult.toTimestampMs(): Long {
    val minutes = groupValues[1].toLong()
    val seconds = groupValues[2].toLong()
    val fraction = groupValues[3]
    val millis = when (fraction.length) {
        0 -> 0L
        1 -> fraction.toLong() * 100L
        2 -> fraction.toLong() * 10L
        else -> fraction.take(3).toLong()
    }
    return minutes * 60_000L + seconds * 1_000L + millis
}

private fun formatTimestamp(valueMs: Long, open: Char, close: Char): String {
    val minutes = valueMs / 60_000L
    val seconds = (valueMs % 60_000L) / 1_000L
    val hundredths = (valueMs % 1_000L) / 10L
    return String.format(java.util.Locale.ROOT, "%c%02d:%02d.%02d%c", open, minutes, seconds, hundredths, close)
}

internal const val DURATION_TOLERANCE_MS = 2_000L
private const val FALLBACK_DELAY_MS = 2_000L
private const val MIN_REASONABLE_RATIO = 0.65
private const val MAX_REASONABLE_RATIO = 1.55

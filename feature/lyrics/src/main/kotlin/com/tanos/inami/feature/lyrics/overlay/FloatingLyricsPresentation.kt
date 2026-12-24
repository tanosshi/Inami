package com.tanos.inami.feature.lyrics.overlay

import androidx.compose.runtime.Immutable
import com.tanos.inami.model.FloatingLyricsOtherLines
import com.tanos.inami.model.FloatingLyricsSettings
import com.tanos.inami.model.FloatingLyricsTranslation
import com.tanos.inami.model.LyricLine

/** [key] names the line for as long as it is on screen, so it can travel to its next place instead of being swapped. */
@Immutable
data class FloatingLyricLine(
    val key: Long,
    val text: String,
    val translation: String? = null,
    val active: Boolean = false,
)

internal const val INTERLUDE = "♪"

/** The lines around [activeIndex]; -1 is the intro, shown as a note with the first lines waiting under it. */
fun floatingLyricLines(
    lines: List<LyricLine>,
    translated: Map<Long, String>,
    activeIndex: Int,
    settings: FloatingLyricsSettings,
    songId: Long = 0L,
): List<FloatingLyricLine> {
    if (lines.isEmpty()) return emptyList()
    val active = activeIndex.coerceIn(-1, lines.lastIndex)
    val others = settings.lineCount - 1
    val before = if (settings.layout.otherLines == FloatingLyricsOtherLines.AROUND) others / 2 else 0
    val first = (active - before).coerceAtLeast(-1)
    val last = (active + others - before).coerceAtMost(lines.lastIndex)
    return (first..last).map { index ->
        val line = lines.getOrNull(index)
        val text = line?.text?.trim().orEmpty().ifEmpty { INTERLUDE }
        val translation = line?.let { translated[it.startMs] }?.trim()
            ?.takeIf { it.isNotEmpty() && text != INTERLUDE && !it.equals(text, ignoreCase = true) }
        val replaces = settings.layout.translation == FloatingLyricsTranslation.REPLACE
        FloatingLyricLine(
            key = songId * KEYS_PER_SONG + index,
            text = if (replaces) translation ?: text else text,
            translation = translation.takeIf { settings.layout.translation == FloatingLyricsTranslation.BELOW },
            active = index == active,
        )
    }
}

/** Each pass counts as a new song, so starting over still moves forward. */
internal fun demoLyricLines(
    lines: List<LyricLine>,
    translated: Map<Long, String>,
    step: Int,
    settings: FloatingLyricsSettings,
): List<FloatingLyricLine> =
    floatingLyricLines(lines, translated, step % lines.size, settings, songId = (step / lines.size).toLong())

fun activeLyricIndex(lines: List<LyricLine>, positionMs: Long): Int {
    var low = 0
    var high = lines.lastIndex
    while (low <= high) {
        val middle = (low + high) ushr 1
        if (lines[middle].startMs <= positionMs) low = middle + 1 else high = middle - 1
    }
    return high
}

private const val KEYS_PER_SONG = 100_000L

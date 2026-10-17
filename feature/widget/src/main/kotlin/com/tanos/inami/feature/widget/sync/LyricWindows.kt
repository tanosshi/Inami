package com.tanos.inami.feature.widget.sync

import com.tanos.inami.feature.widget.model.LyricWindow
import com.tanos.inami.model.Lyrics

private const val MUSIC_NOTE = "♪"

internal fun lyricWindow(lyrics: Lyrics, positionMs: Long): LyricWindow? = when (lyrics) {
    is Lyrics.Synced -> {
        val lines = lyrics.lines
        if (lines.isEmpty()) {
            null
        } else {
            val index = lines.indexOfLast { it.startMs <= positionMs }
            val previous = (index - 1 downTo 0).firstNotNullOfOrNull { lines[it].text.takeIf(String::isNotBlank) }
            val next = (index + 1 until lines.size).firstNotNullOfOrNull { lines[it].text.takeIf(String::isNotBlank) }
            LyricWindow(
                previous = previous,
                current = lines.getOrNull(index)?.text?.takeIf(String::isNotBlank) ?: MUSIC_NOTE,
                next = next,
            )
        }
    }
    is Lyrics.Plain -> {
        val lines = lyrics.text.lineSequence().map(String::trim).filter(String::isNotEmpty).take(3).toList()
        lines.firstOrNull()?.let { LyricWindow(previous = null, current = it, next = lines.getOrNull(1), synced = false) }
    }
    Lyrics.Instrumental -> LyricWindow(current = "$MUSIC_NOTE Instrumental", synced = false)
    Lyrics.None -> null
}

internal fun nextLyricChange(lyrics: Lyrics, positionMs: Long): Long? {
    if (lyrics !is Lyrics.Synced) return null
    val next = lyrics.lines.firstOrNull { it.startMs > positionMs } ?: return null
    return next.startMs - positionMs
}

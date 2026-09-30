package com.tanos.inami.feature.lyrics.overlay

import com.tanos.inami.model.Lyrics

data class FloatingLyricsPresentation(
    val lines: List<String>,
    val activeIndex: Int,
)

fun floatingLyricsPresentation(lyrics: Lyrics, positionMs: Long): FloatingLyricsPresentation = when (lyrics) {
    is Lyrics.Synced -> FloatingLyricsPresentation(
        lines = lyrics.lines.map { it.text },
        activeIndex = lyrics.lines.indexOfLast { it.startMs <= positionMs }.coerceAtLeast(0),
    )
    is Lyrics.Plain -> FloatingLyricsPresentation(
        lines = lyrics.text.lineSequence().map(String::trim).filter(String::isNotEmpty).toList(),
        activeIndex = 0,
    )
    Lyrics.Instrumental -> FloatingLyricsPresentation(listOf("Instrumental"), 0)
    Lyrics.None -> FloatingLyricsPresentation(emptyList(), 0)
}

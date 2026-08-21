package com.tanos.inami.feature.lyrics.overlay

import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import org.junit.Assert.assertEquals
import org.junit.Test

class FloatingLyricsPresentationTest {
    @Test
    fun syncedLyricsTrackPlaybackPosition() {
        val result = floatingLyricsPresentation(
            Lyrics.Synced(
                listOf(
                    LyricLine(0L, "first"),
                    LyricLine(1_000L, "second"),
                    LyricLine(2_000L, "third"),
                ),
            ),
            positionMs = 1_500L,
        )
        assertEquals(1, result.activeIndex)
        assertEquals(listOf("first", "second", "third"), result.lines)
    }

    @Test
    fun plainLyricsDropBlankLines() {
        assertEquals(
            listOf("one", "two"),
            floatingLyricsPresentation(Lyrics.Plain("one\n\n two "), 0L).lines,
        )
    }
}

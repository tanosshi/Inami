package com.tanos.inami.feature.lyrics

import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.TranslatedLyricsPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class LyricNotesTest {
    private val original = synced(0L to "夜空に", 1_000L to "", 2_000L to "Oh yeah", 3_000L to "朝まで")

    private fun synced(vararg lines: Pair<Long, String>) = Lyrics.Synced(lines.map { (at, text) -> LyricLine(at, text) })

    private fun state(translated: Lyrics, place: TranslatedLyricsPlace = TranslatedLyricsPlace.ABOVE, shown: Boolean = true) =
        LyricsUiState(lyrics = original, translated = translated, showTranslated = shown, translatedLyricsPlace = place)

    @Test
    fun `a small translation keeps the original lyrics on screen`() {
        val state = state(synced(0L to "In the night sky", 2_000L to "Oh, yeah!", 3_000L to "Until morning"))
        assertSame(original, state.displayedLyrics)
        assertEquals(listOf("In the night sky"), state.notes?.get(0))
        assertEquals("a repeated line needs no note", emptyList<String>(), state.notes?.get(2))
        assertEquals("a dropped line shifts nothing", listOf("Until morning"), state.notes?.get(3))
    }

    @Test
    fun `replacing and hiding leave no notes`() {
        val translated = synced(0L to "In the night sky")
        assertSame(translated, state(translated, TranslatedLyricsPlace.REPLACE).displayedLyrics)
        assertNull(state(translated, TranslatedLyricsPlace.REPLACE).notes)
        assertNull(state(translated, shown = false).notes)
    }

    @Test
    fun `a translation that fits no line replaces the lyrics`() {
        val plain = Lyrics.Plain("In the night sky")
        assertNull(state(plain).notes)
        assertSame(plain, state(plain).displayedLyrics)
    }

    @Test
    fun `lines that start together keep their order`() {
        val duet = synced(0L to "하나", 0L to "둘")
        assertEquals(listOf("One", "Two"), alignedLines(duet, synced(0L to "One", 0L to "Two")))
    }

    @Test
    fun `plain lyrics carry each note above its line`() {
        val lyrics = Lyrics.Plain("하나\n\n둘")
        val lines = alignedLines(lyrics, Lyrics.Plain("One\n\nTwo"))!!
        val text = lyrics.withNotes(lyricNotes(lyrics, listOf(lines)), androidx.compose.ui.text.TextStyle(), androidx.compose.ui.graphics.Color.White)
        assertEquals("One\n하나\n\nTwo\n둘", text.text)
    }
}

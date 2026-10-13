package com.tanos.inami.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsFileMatchingTest {

    private fun match(vararg files: String, title: String = "Shape of You", audio: String? = "Shape of You.mp3") =
        LyricsFileMatching.bestMatch(files.toList(), title, "Ed Sheeran", audio)

    @Test
    fun `title followed or led by the artist matches`() {
        assertEquals("Shape of You - Ed Sheeran.lrc", match("Shape of You - Ed Sheeran.lrc"))
        assertEquals("Ed Sheeran - Shape of You.lrc", match("Ed Sheeran - Shape of You.lrc"))
    }

    @Test
    fun `lyric decorations and track numbers are ignored`() {
        assertEquals("Shape of You (Lyrics).lrc", match("Shape of You (Lyrics).lrc"))
        assertEquals("03. Shape of You [synced lyrics].lrc", match("03. Shape of You [synced lyrics].lrc"))
        assertEquals("shape_of_you.txt", match("shape_of_you.txt"))
    }

    @Test
    fun `audio file name is used when the tag title differs`() {
        assertEquals(
            "01 - Shape Of You.lrc",
            match("01 - Shape Of You.lrc", title = "Shape of You (Official Audio)", audio = "01 - Shape Of You.flac"),
        )
    }

    @Test
    fun `numbers that belong to the title are kept`() {
        assertEquals(
            "7 Rings.lrc",
            LyricsFileMatching.bestMatch(listOf("7 Rings.lrc", "Rings.lrc"), "7 Rings", "Ariana Grande", "7 Rings.mp3"),
        )
    }

    @Test
    fun `other songs and other versions never match`() {
        assertNull(match("Perfect - Ed Sheeran.lrc", "Thinking Out Loud.lrc"))
        assertNull(match("Shape of You (Acoustic).lrc", "Shape of You - Remix.lrc"))
    }

    @Test
    fun `the closest name wins`() {
        assertEquals(
            "Shape of You - Ed Sheeran.lrc",
            match("Shape of You Galway Girl.lrc", "Shape of You - Ed Sheeran.lrc"),
        )
    }
}

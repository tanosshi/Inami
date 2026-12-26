package com.tanos.inami.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsDocumentTest {
    private val timed = LyricsDocument.parse("[ar:Someone]\n[00:01.00]one\n[00:04.00]two\n[00:08.50]three")

    private fun LyricsDocument.times() = lines.map { it.timeMs }

    @Test
    fun `reading and writing keeps lines, tags and word stamps`() {
        val raw = "[ar:Someone]\n[00:01.00]<00:01.00>one <00:01.50>more<00:02.00>\n[00:04.00]two"
        val document = LyricsDocument.parse(raw)

        assertEquals("one more\ntwo", document.text)
        assertEquals(raw, document.toLrc())
    }

    @Test
    fun `section names stay lines of the text`() {
        assertEquals("[Chorus: Someone]\nla", LyricsDocument.parse("[Chorus: Someone]\nla").text)
    }

    @Test
    fun `a changed line keeps its time and the others keep everything`() {
        val changed = timed.withText("one\ntwo again\nthree")

        assertEquals(listOf(1_000L, 4_000L, 8_500L), changed.times())
        assertEquals("two again", changed.lines[1].text)
        assertEquals(timed.lines[2], changed.lines[2])
    }

    @Test
    fun `a new line has no time and a removed line takes its time along`() {
        assertEquals(listOf(1_000L, null, 4_000L, 8_500L), timed.withText("one\nnew\ntwo\nthree").times())
        assertEquals(listOf(1_000L, 8_500L), timed.withText("one\nthree").times())
        assertTrue(timed.withText("").lines.isEmpty())
    }

    @Test
    fun `pasted timed lines bring their times`() {
        val pasted = LyricsDocument().withText("[ti:Song]\n[00:03.00]b\n[00:01.00]a")

        assertEquals("a\nb", pasted.text)
        assertEquals(listOf(1_000L, 3_000L), pasted.times())
        assertEquals(listOf("[ti:Song]"), pasted.header)
    }

    @Test
    fun `a line sung twice becomes two lines in order`() {
        val document = LyricsDocument.parse("[00:01.00][00:09.00]again\n[00:05.00]between")

        assertEquals("again\nbetween\nagain", document.text)
        assertEquals(3, document.lines.map { it.id }.toSet().size)
    }

    @Test
    fun `a tapped time never lands before the line above and clears later lines it passes`() {
        assertEquals(listOf(1_000L, 1_010L, 8_500L), timed.timed(1, 200L).times())
        assertEquals(listOf(1_000L, 9_000L, null), timed.timed(1, 9_004L).times())
    }

    @Test
    fun `nudging stops at the neighbours`() {
        val id = timed.lines[1].id

        assertEquals(3_900L, timed.nudged(id, -100L).lines[1].timeMs)
        assertEquals(1_010L, timed.nudged(id, -60_000L).lines[1].timeMs)
        assertEquals(8_490L, timed.nudged(id, 60_000L).lines[1].timeMs)
    }

    @Test
    fun `shifting everything moves word stamps too and stops at the start`() {
        val words = LyricsDocument.parse("[00:01.00]<00:01.00>one <00:01.50>more\n[00:04.00]two")

        assertEquals("[00:01.50]<00:01.50>one <00:02.00>more\n[00:04.50]two", words.shifted(500L).toLrc())
        assertEquals(listOf(0L, 3_000L), words.shifted(-5_000L).times())
    }

    @Test
    fun `saving spreads lines without a time between the timed ones`() {
        val saved = LyricsDocument.parse(timed.withText("start\none\na\n\nb\ntwo\nthree\nend").let { it.copy(lines = it.lines) }.forSaving())

        assertEquals("start\none\na\nb\ntwo\nthree\nend", saved.text)
        assertTrue(saved.times().all { it != null })
        assertEquals(saved.times().map { it!! }.sorted(), saved.times())
        assertEquals("plain\n\nverse", LyricsDocument.parse("plain\n\nverse").forSaving())
    }

    @Test
    fun `the same lyrics match however they were reached`() {
        assertTrue(timed.withText("one\ntwo!\nthree").withText("one\ntwo\nthree").matches(timed))
        assertFalse(timed.shifted(100L).matches(timed))
        assertNull(timed.withoutTimes().lines.firstNotNullOfOrNull { it.timeMs })
    }
}

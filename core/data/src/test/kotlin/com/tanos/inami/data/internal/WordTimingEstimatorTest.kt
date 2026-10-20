package com.tanos.inami.data.internal

import com.tanos.inami.model.LyricLine
import com.tanos.inami.model.Lyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordTimingEstimatorTest {

    @Test
    fun `words split the line by syllables and rebuild its text`() {
        val lines = listOf(LyricLine(10_000L, "Look at the beautiful stars"), LyricLine(14_000L, "Next"))

        val line = WordTimingEstimator.estimate(lines).first()

        assertTrue(line.wordsEstimated)
        assertEquals(line.text, line.words.joinToString("") { it.text })
        assertEquals(10_000L, line.words.first().startMs)
        assertTrue(line.words.zipWithNext().all { (a, b) -> a.endMs <= b.startMs && a.startMs < b.startMs })
        val beautiful = line.words.first { it.text.startsWith("beautiful") }
        val the = line.words.first { it.text.startsWith("the") }
        assertTrue(beautiful.endMs - beautiful.startMs > (the.endMs - the.startMs) * 2)
        assertTrue(line.words.last().endMs <= 14_000L)
    }

    @Test
    fun `the sweep pauses at punctuation and holds the last word`() {
        val lines = listOf(LyricLine(0L, "Stay, stay with me"), LyricLine(4_000L, "Next"))

        val words = WordTimingEstimator.estimate(lines).first().words

        assertTrue(words[1].startMs > words[0].endMs)
        assertEquals(words[1].endMs, words[2].startMs)
        val last = words.last()
        val middle = words[2]
        assertTrue(last.endMs - last.startMs > middle.endMs - middle.startMs)
    }

    @Test
    fun `instrumental gap after a line does not stretch the sweep`() {
        val lines = listOf(LyricLine(0L, "Hello there"), LyricLine(60_000L, "After the solo"))

        val line = WordTimingEstimator.estimate(lines).first()

        assertTrue(line.words.last().endMs < 3_000L)
    }

    @Test
    fun `japanese splits per character and keeps punctuation on its character`() {
        assertEquals(listOf("夜", "に", "駆", "け", "る、", "君"), WordTimingEstimator.tokenize("夜に駆ける、君"))
        assertEquals(listOf("Hey ", "夜"), WordTimingEstimator.tokenize("Hey 夜"))
    }

    @Test
    fun `real word timing and blank lines are left alone`() {
        val raw = "[00:01.00]<00:01.00>Real <00:01.50>words<00:02.00>\n[00:03.00]Line only here\n[00:06.00]"

        val parsed = LrcParser.parse(raw, wordTiming = true, predictWords = true) as Lyrics.Synced

        assertEquals(false, parsed.lines[0].wordsEstimated)
        assertEquals(1_500L, parsed.lines[0].words[1].startMs)
        assertTrue(parsed.lines[1].wordsEstimated)
        assertEquals(3, parsed.lines[1].words.size)
    }

    @Test
    fun `prediction needs word timing switched on`() {
        val parsed = LrcParser.parse("[00:03.00]Line only here\n[00:06.00]Next", wordTiming = false, predictWords = true)
            as Lyrics.Synced

        assertTrue(parsed.lines.all { it.words.isEmpty() })
    }

    @Test
    fun `syllable estimate handles silent e and non latin scripts`() {
        assertEquals(1, WordTimingEstimator.syllables("time "))
        assertEquals(3, WordTimingEstimator.syllables("beautiful"))
        assertEquals(2, WordTimingEstimator.syllables("사랑"))
        assertEquals(2, WordTimingEstimator.syllables("любовь"))
    }
}

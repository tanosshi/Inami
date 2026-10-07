package com.tanos.inami.data.metadata.fetchers

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsMatchGateTest {

    @Test
    fun `numbered parts and dates must match`() {
        assertFalse(LyricsMatchGate.numbersAgree("2019-05-01 Part 5", "2019-05-01 Part 3"))
        assertFalse(LyricsMatchGate.numbersAgree("2020-06-01 Part 1", "2019-05-01 Part 1"))
        assertTrue(LyricsMatchGate.numbersAgree("2019-05-01 Part 5", "2019-05-01 Part 5"))
        assertTrue(LyricsMatchGate.numbersAgree("Shine On (2011 Remaster)", "Shine On"))
        assertTrue(LyricsMatchGate.numbersAgree("99 Luftballons", null))
    }

    @Test
    fun `different artists are rejected unless scripts differ`() {
        assertFalse(LyricsMatchGate.artistAgrees("my head hurts", "Ariana Grande"))
        assertTrue(LyricsMatchGate.artistAgrees("Rory in early 20s", "Loli in early 20s"))
        assertTrue(LyricsMatchGate.artistAgrees("datfootdive, savethejoy", "Datfootdive & savethejoy"))
        assertTrue(LyricsMatchGate.artistAgrees("Ichiko Aoba", "青葉市子"))
        assertTrue(LyricsMatchGate.artistAgrees("DECO*27", "DECO＊27"))
        assertTrue(LyricsMatchGate.artistAgrees("PinkPantheress", null))
    }

    @Test
    fun `lyrics for a different length recording are rejected`() {
        assertFalse(LyricsMatchGate.durationAgrees(121_000, null, 228_000))
        assertFalse(LyricsMatchGate.durationAgrees(64_000, 143_000, null))
        assertTrue(LyricsMatchGate.durationAgrees(237_000, 240_000, 230_000))
        assertTrue(LyricsMatchGate.durationAgrees(600_000, 680_000, null))
        assertTrue(LyricsMatchGate.durationAgrees(null, 143_000, 228_000))
    }
}

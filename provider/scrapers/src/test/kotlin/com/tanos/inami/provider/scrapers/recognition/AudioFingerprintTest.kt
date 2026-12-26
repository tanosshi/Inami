package com.tanos.inami.provider.scrapers.recognition

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioFingerprintTest {
    private fun noise(seconds: Int): ShortArray {
        var state = 12345
        return ShortArray(AudioFingerprint.SAMPLE_RATE * seconds) {
            state = state * 1664525 + 1013904223
            (state ushr 16).toShort()
        }
    }

    /** The expected values come from Metrolist's own test of the code this is adapted from. */
    @Test
    fun `matches the reference fingerprint`() {
        val encoded = AudioFingerprint().apply { add(noise(seconds = 12)) }.encode()
        assertEquals(13241, encoded.length)
        assertEquals(-771824122, encoded.hashCode())
    }

    @Test
    fun `sound that arrives in odd pieces with checks in between gives the same fingerprint`() {
        val sound = noise(seconds = 5)
        val whole = AudioFingerprint().apply { add(sound) }
        val pieces = AudioFingerprint()
        sound.asList().chunked(777).forEach { piece ->
            pieces.add(piece.toShortArray())
            pieces.encode()
        }
        assertEquals(whole.encode(), pieces.encode())
        assertEquals(5_000L, pieces.durationMs)
    }
}

package com.tanos.inami.provider.soulseek.share

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareQualityTest {
    private fun probe(kbps: Int) = ShareQuality.Probe(kbps, 200)

    @Test
    fun `lossless is shared without probing`() {
        listOf("flac", "alac", "ape", "wv", "wav", "aiff", "aif").forEach { assertTrue(it, ShareQuality.accepts(it, null)) }
    }

    @Test
    fun `lossy needs a known bitrate at the floor`() {
        assertTrue(ShareQuality.accepts("mp3", probe(320)))
        assertTrue(ShareQuality.accepts("mp3", probe(256)))
        assertFalse(ShareQuality.accepts("mp3", probe(192)))
        assertFalse(ShareQuality.accepts("mp3", probe(128)))
        assertFalse(ShareQuality.accepts("mp3", null))
        assertFalse(ShareQuality.accepts("mp3", probe(0)))
        assertTrue(ShareQuality.accepts("m4a", probe(900)))
        assertFalse(ShareQuality.accepts("m4a", probe(128)))
        assertTrue(ShareQuality.accepts("opus", probe(192)))
        assertFalse(ShareQuality.accepts("ogg", probe(160)))
    }

    @Test
    fun `wma is never shared`() {
        assertFalse(ShareQuality.accepts("wma", probe(320)))
    }

    @Test
    fun `peers see bitrate and length`() {
        assertArrayEquals(intArrayOf(0, 320, 1, 200), ShareEntry("a\\b.mp3", "x", 1, 320, 200).attributes)
        assertArrayEquals(IntArray(0), ShareEntry("a\\b.flac", "x", 1).attributes)
    }
}

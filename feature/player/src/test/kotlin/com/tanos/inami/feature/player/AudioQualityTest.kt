package com.tanos.inami.feature.player

import com.tanos.inami.model.QualityBadgeStyle
import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioQualityTest {

    private val song = Song(id = 1L, title = "t", artist = "a", album = "b", durationMs = 1L, sourceUri = "")

    @Test
    fun `hi-res flac is labelled from the decoder format`() {
        val quality = AudioQuality.resolve(song, "FLAC", 96_000, 24, null, null)
        assertEquals("Hi-Res Lossless", quality.label(QualityBadgeStyle.LOSSLESS))
        assertEquals("FLAC 24/96kHz", quality.label(QualityBadgeStyle.DETAILED))
    }

    @Test
    fun `cd quality keeps the fractional rate`() {
        val quality = AudioQuality.resolve(song, "FLAC", 44_100, 16, null, null)
        assertEquals("Lossless", quality.label(QualityBadgeStyle.LOSSLESS))
        assertEquals("FLAC 16/44.1kHz", quality.label(QualityBadgeStyle.DETAILED))
    }

    @Test
    fun `lossy streams hide the lossless tag but show bitrate`() {
        val quality = AudioQuality.resolve(song, "AAC", 44_100, null, 256_000, null)
        assertNull(quality.label(QualityBadgeStyle.LOSSLESS))
        assertEquals("AAC 256 kbps", quality.label(QualityBadgeStyle.DETAILED))
    }

    @Test
    fun `stream source leads the tag and stands alone when quality has nothing to say`() {
        val quality = AudioQuality.resolve(song, "AAC", 44_100, null, 256_000, null).copy(origin = "YouTube")
        assertEquals("YouTube", quality.label(QualityBadgeStyle.LOSSLESS))
        assertEquals("YouTube · AAC 256 kbps", quality.label(QualityBadgeStyle.DETAILED))
        assertNull(quality.label(QualityBadgeStyle.HIDDEN))
    }

    @Test
    fun `song tags fill in before the decoder reports`() {
        val tagged = song.copy(mimeType = "audio/flac", sampleRate = 48_000)
        val quality = AudioQuality.resolve(tagged, null, null, null, null, null)
        assertEquals("Lossless", quality.label(QualityBadgeStyle.LOSSLESS))
        assertEquals("FLAC 48kHz", quality.label(QualityBadgeStyle.DETAILED))
    }

    @Test
    fun `dsd counts as hi-res`() {
        val quality = AudioQuality.resolve(song, "DSD64 (DSD)", 2_822_400, 1, null, 2_822_400)
        assertEquals("Hi-Res Lossless", quality.label(QualityBadgeStyle.LOSSLESS))
        assertEquals("DSD64", quality.label(QualityBadgeStyle.DETAILED))
    }

    @Test
    fun `hidden style never labels`() {
        assertNull(AudioQuality.resolve(song, "FLAC", 96_000, 24, null, null).label(QualityBadgeStyle.HIDDEN))
    }
}

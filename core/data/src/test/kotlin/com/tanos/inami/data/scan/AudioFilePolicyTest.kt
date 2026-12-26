package com.tanos.inami.data.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFilePolicyTest {
    @Test
    fun `playlist extensions are rejected even with audio mime types`() {
        assertFalse(isScannableAudioFile("playlist.m3u", "audio/x-mpegurl", 4_096))
        assertFalse(isScannableAudioFile("PLAYLIST.M3U8", "audio/mpegurl", 4_096))
    }

    @Test
    fun `files smaller than one kilobyte are rejected`() {
        assertFalse(isScannableAudioFile("tiny.mp3", "audio/mpeg", 1_023))
        assertTrue(isScannableAudioFile("edge.mp3", "audio/mpeg", 1_024))
    }

    @Test
    fun `supported audio files are accepted by mime or extension`() {
        assertTrue(isScannableAudioFile("track.bin", "audio/flac", 8_192))
        assertTrue(isScannableAudioFile("track.flac", null, 8_192))
    }

    @Test
    fun `opus files are told apart from vorbis`() {
        assertEquals("audio/opus", audioMimeType("Song.OPUS", "audio/ogg"))
        assertEquals("audio/ogg", audioMimeType("Song.ogg", "audio/ogg"))
        assertEquals("audio/flac", audioMimeType("Song.flac", "audio/flac"))
        assertEquals(null, audioMimeType("Song.opus", null))
    }
}

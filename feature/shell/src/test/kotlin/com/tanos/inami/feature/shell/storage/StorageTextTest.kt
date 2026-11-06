package com.tanos.inami.feature.shell.storage

import com.tanos.inami.feature.shell.device.FormatSupport
import com.tanos.inami.feature.shell.device.khz
import com.tanos.inami.feature.shell.device.playable
import com.tanos.inami.model.CleanableItem
import com.tanos.inami.model.LibraryFormatUsage
import com.tanos.inami.model.StorageCleanTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageTextTest {

    @Test
    fun `mime types map to the labels the format probe uses`() {
        assertEquals("FLAC", mimeLabel("audio/flac"))
        assertEquals("MP3", mimeLabel("audio/mpeg"))
        assertEquals("AAC", mimeLabel("audio/mp4"))
        assertEquals("Opus", mimeLabel("audio/opus"))
        assertEquals("Ogg Vorbis", mimeLabel("audio/ogg"))
        assertEquals("WAV", mimeLabel("audio/x-wav"))
        assertEquals("Unknown", mimeLabel(""))
        assertEquals("Unknown", mimeLabel(null))
    }

    @Test
    fun `relative ages read naturally`() {
        val now = 1_000_000_000L
        val day = 86_400L
        assertEquals("today", ago(now, now - 60))
        assertEquals("yesterday", ago(now, now - day))
        assertEquals("12 days ago", ago(now, now - 12 * day))
        assertEquals("6 months ago", ago(now, now - 183 * day))
        assertEquals("a year ago", ago(now, now - 400 * day))
        assertEquals("3 years ago", ago(now, now - 3 * 365 * day))
    }

    @Test
    fun `database-only items are empty by entry count, file items by size`() {
        assertTrue(CleanableItem(StorageCleanTarget.STREAM_CACHE, bytes = 0L, entries = null).isEmpty())
        assertFalse(CleanableItem(StorageCleanTarget.STREAM_CACHE, bytes = 10L, entries = null).isEmpty())
        assertTrue(CleanableItem(StorageCleanTarget.TELEMETRY, bytes = null, entries = 0).isEmpty())
        assertFalse(CleanableItem(StorageCleanTarget.TELEMETRY, bytes = null, entries = 4).isEmpty())
    }

    @Test
    fun `library formats are playable only with a decoder`() {
        val formats = listOf(
            support("FLAC", decoder = true),
            support("Opus", decoder = true),
            support("WAV", decoder = true),
            support("ALAC", decoder = false),
        )
        assertTrue(playable(usage("audio/flac"), formats))
        assertTrue(playable(usage("audio/webm"), formats))
        assertTrue(playable(usage("audio/aiff"), formats))
        assertTrue(playable(usage("unknown"), formats))
        assertFalse(playable(usage("audio/alac"), formats))
        assertFalse(playable(usage("audio/x-ms-wma"), formats))
    }

    @Test
    fun `sample rates format as kilohertz`() {
        assertEquals("48 kHz", khz(48_000))
        assertEquals("44.1 kHz", khz(44_100))
        assertEquals("192 kHz", khz(192_000))
    }

    private fun usage(mime: String) = LibraryFormatUsage(mime, songs = 3, bytes = 1L, hiResSongs = 0, maxSampleRate = null)

    private fun support(label: String, decoder: Boolean) = FormatSupport(
        label = label,
        decoder = decoder,
        hardware = false,
        inamiEngine = false,
        offload = false,
        passthrough = false,
        maxSampleRate = null,
        maxChannels = null,
        surround = false,
    )
}

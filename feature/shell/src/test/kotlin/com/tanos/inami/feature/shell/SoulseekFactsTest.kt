package com.tanos.inami.feature.shell

import com.tanos.inami.model.SoulseekSearchItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoulseekFactsTest {
    @Test
    fun `quality and facts are read from the file`() {
        val flac = SoulseekSearchItem("peer", "@@x\\Music\\01 Song (Live).flac", 32L * 1024 * 1024, durationSeconds = 185)
        assertTrue(flac.quality().lossless)
        assertEquals("01 Song (Live) · 3:05 · 32 MB · from peer", flac.facts())

        val mp3 = SoulseekSearchItem("peer", "a/song.mp3", 0, bitrateKbps = 320)
        assertFalse(mp3.quality().lossless)
        assertEquals("MP3, 320 kbps", mp3.quality().label)
        assertEquals("song · from peer", mp3.facts())
    }
}

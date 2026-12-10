package com.tanos.inami.provider.soundcloud.network.soundcloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SoundCloudTranscodingTest {

    private fun candidate(
        preset: String,
        protocol: String = "hls",
        snipped: Boolean = false,
        mimeType: String? = "audio/mp4",
    ) = SoundCloudTranscoding(
        url = "https://api-v2.soundcloud.com/media/$preset",
        preset = preset,
        protocol = protocol,
        mimeType = mimeType,
        bitrateKbps = null,
        snipped = snipped,
    )

    @Test
    fun `aac 160 wins over aac 96`() {
        val chosen = selectSoundCloudTranscoding(listOf(candidate("aac_96k"), candidate("aac_160k")))

        assertEquals("aac_160k", chosen?.preset)
    }

    @Test
    fun `progressive wins at the same preset`() {
        val chosen = selectSoundCloudTranscoding(
            listOf(candidate("aac_160k"), candidate("aac_160k", protocol = "progressive")),
        )

        assertEquals("progressive", chosen?.protocol)
    }

    @Test
    fun `a snipped preview is never chosen`() {
        assertNull(selectSoundCloudTranscoding(listOf(candidate("aac_160k", snipped = true))))
    }

    @Test
    fun `a full stream beats a snipped one`() {
        val chosen = selectSoundCloudTranscoding(
            listOf(candidate("aac_160k", snipped = true), candidate("aac_96k")),
        )

        assertEquals("aac_96k", chosen?.preset)
    }

    @Test
    fun `aac ranks above the retired mp3 and opus presets`() {
        assertEquals(true, presetRank("aac_160k") > presetRank("aac_96k"))
        assertEquals(true, presetRank("aac_96k") > presetRank("mp3_1_0"))
        assertEquals(true, presetRank("mp3_1_0") > presetRank("opus_0_0"))
    }
}

package com.tanos.inami.externalaudio

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** Descriptors of real DACs, dongles and interfaces, from public lsusb dumps. Skipped in a checkout without the dumps. */
class RealDacDescriptorsTest {
    private val dacs = javaClass.getResourceAsStream("/real-dacs.txt")?.bufferedReader()?.readLines().orEmpty()
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .associate { line -> line.substringBefore('|') to line.substringAfter('|').chunked(2).map { it.toInt(16).toByte() }.toByteArray() }

    /**
     * Playback PCM per DAC as interface.alternate:channels x bits/slot bytes, read off the dumps by hand. 8-bit modes and modes
     * that take undecoded AC-3 for S/PDIF are left out: PCM sent to the latter would be noise.
     */
    private val expected = mapOf(
        "Audinst HUD-mx2" to "1.2:2x16/2 1.3:2x24/3",
        "Focusrite Scarlett 18i8" to "1.1:20x24/4 1.2:16x24/4 1.3:10x24/4",
        "C-Media 0d8c:0304" to "1.1:2x16/2 1.2:2x24/4 2.1:2x16/2 2.2:2x24/4",
        "Focusrite Scarlett 18i20" to "1.1:20x24/4 1.2:16x24/4",
        "GYROCOM 1852:7921" to "3.1:2x16/2 3.2:2x24/3",
        "Allen & Heath Xone:23C" to "1.1:2x24/3",
        "Creative 041e:30df" to "1.1:2x16/2 1.2:2x24/3 1.3:6x16/2 1.4:6x24/3 1.5:2x16/2 1.6:2x24/3",
        "XMOS 20b1:000a" to "1.1:2x32/4 1.2:2x24/3",
        "Khadas Tone2 Pro" to "1.1:2x32/4 1.2:2x24/4",
        "Conexant CX31993" to "1.1:2x16/2 1.2:2x24/3 1.3:2x32/4",
        "MOTU M4" to "1.1:4x24/4",
        "Schiit 0d8c:0319" to "1.1:2x16/2 1.2:2x24/3 1.3:2x32/4",
        "TI PCM2902" to "1.1:2x16/2 1.2:1x16/2",
    )

    @Before
    fun needsDumps() = assumeTrue("real-dacs.txt is missing", dacs.isNotEmpty())

    @Test
    fun everyPlaybackFormatIsRead() {
        val read = dacs.mapValues { (_, raw) ->
            parse(raw).formats.sortedWith(compareBy({ it.interfaceNumber }, { it.alternateSetting })).joinToString(" ") {
                "${it.interfaceNumber}.${it.alternateSetting}:${it.channelCount}x${it.bitDepth}/${it.subslotSizeBytes}"
            }
        }
        assertEquals(expected.entries.joinToString("\n"), expected.keys.joinToString("\n") { "$it=${read[it]}" })
    }

    @Test
    fun musicAndDolbySurroundReachEveryDac() {
        val refused = dacs.flatMap { (name, raw) ->
            val capabilities = parse(raw).copy(highSpeed = true)
            listOf(44_100, 48_000).flatMap { rate -> listOf(1, 2, 3, 6, 8).map { rate to it } }.mapNotNull { (rate, channels) ->
                val request = UsbPcmRequest(rate, channels, UsbPcmEncoding.PCM_24)
                val plan = UsbOutputPlanner.plan(capabilities, request, allowResampling = true, allowChannelMixing = true)
                if (plan == null) "$name: $channels channels at $rate Hz" else null
            }
        }
        assertEquals("", refused.joinToString("\n"))
    }

    private fun parse(raw: ByteArray): UsbAudioCapabilities = UsbAudioDescriptorParser.parse(raw, 1).getOrThrow()
}

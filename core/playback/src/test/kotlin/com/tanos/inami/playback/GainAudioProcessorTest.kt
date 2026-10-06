package com.tanos.inami.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import com.tanos.inami.playback.audio.GainAudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Test
import kotlin.math.pow

class GainAudioProcessorTest {

    private fun stereo16bit(sampleRate: Int = 44_100): AudioFormat =
        AudioFormat(sampleRate, /* channelCount = */ 2, C.ENCODING_PCM_16BIT)

    private fun pcm(vararg samples: Short): ByteBuffer =
        ByteBuffer.allocate(samples.size * 2).order(ByteOrder.nativeOrder()).apply {
            samples.forEach { putShort(it) }
            flip()
        }

    private fun GainAudioProcessor.process(input: ByteBuffer): ShortArray {
        configure(stereo16bit())
        flush()
        queueInput(input)
        val out = getOutput()
        val shorts = ShortArray(out.remaining() / 2)
        val view = out.order(ByteOrder.nativeOrder()).asShortBuffer()
        view.get(shorts)
        return shorts
    }

    @Test
    fun nullGain_isUnity() {
        val p = GainAudioProcessor()
        p.setGain(dbGain = null, peak = null)
        assertEquals(1f, p.currentFactor, 1e-6f)
        val out = p.process(pcm(1000, -1000, 500, -500))
        assertEquals(listOf<Short>(1000, -1000, 500, -500), out.toList())
    }

    @Test
    fun negativeGain_scalesDown() {
        val p = GainAudioProcessor()
        p.setGain(dbGain = -6f, peak = null)
        val expectedFactor = 10.0.pow(-6.0 / 20.0).toFloat()
        assertEquals(expectedFactor, p.currentFactor, 1e-4f)
        val out = p.process(pcm(1000, -1000))
        // TPDF dither may move the result by at most one LSB around the exact product.
        assertEquals(1000 * expectedFactor, out[0].toFloat(), 1.5f)
        assertEquals(-1000 * expectedFactor, out[1].toFloat(), 1.5f)
    }

    @Test
    fun unityGain_keeps24BitSamplesBitExact() {
        val p = GainAudioProcessor()
        p.setGain(dbGain = null, peak = null)
        p.configure(AudioFormat(96_000, 2, C.ENCODING_PCM_24BIT))
        p.flush()
        val samples = byteArrayOf(0x01, 0x00, 0x80.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x7F, 0x55, 0x33, 0x11, 0x00, 0x00, 0x00)
        p.queueInput(ByteBuffer.wrap(samples))
        val out = p.getOutput()
        val bytes = ByteArray(out.remaining()).also(out::get)
        assertEquals(samples.toList(), bytes.toList())
    }

    @Test
    fun gain_processesFloatWithoutNarrowing() {
        val p = GainAudioProcessor()
        p.setGain(dbGain = -6.0206f, peak = null)
        p.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        p.flush()
        val input = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putFloat(0.5f).putFloat(-0.25f)
        input.flip()
        p.queueInput(input)
        val out = p.getOutput().order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0.25f, out.float, 1e-6f)
        assertEquals(-0.125f, out.float, 1e-6f)
    }

    @Test
    fun clippingGuard_capsBoostByInversePeak() {
        val p = GainAudioProcessor()
        p.setGain(dbGain = 12f, peak = 0.5f)
        assertEquals(2.0f, p.currentFactor, 1e-4f)
    }

    @Test
    fun boost_clampsAtFullScale_noOverflow() {
        val p = GainAudioProcessor()
        p.setGain(dbGain = 12f, peak = null) // ~4x boost, no guard
        val out = p.process(pcm(Short.MAX_VALUE, Short.MIN_VALUE))
        assertEquals(Short.MAX_VALUE, out[0]) // clamped, did not wrap to negative
        assertEquals(Short.MIN_VALUE, out[1])
    }

    @Test
    fun preAmpOnly_appliesWithoutTagGain() {
        val p = GainAudioProcessor()
        p.setGain(dbGain = null, peak = null, preAmpDb = -6f)
        assertTrue(p.currentFactor < 1f)
    }
}

package com.tanos.inami.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatPeakGuardTest {
    private fun buffer(samples: FloatArray): ByteBuffer =
        ByteBuffer.allocateDirect(samples.size * 4).order(ByteOrder.nativeOrder()).apply {
            samples.forEach(::putFloat)
            flip()
        }

    private fun run(guard: FloatPeakGuard, samples: FloatArray): FloatArray {
        guard.queueInput(buffer(samples))
        val output = guard.getOutput().order(ByteOrder.nativeOrder())
        return FloatArray(output.remaining() / 4) { output.getFloat(output.position() + it * 4) }
    }

    private fun guard(enabled: Boolean = true) = FloatPeakGuard { enabled }.apply {
        configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
    }

    @Test
    fun samplesWithinFullScale_passUntouched() {
        val samples = FloatArray(960) { if (it % 2 == 0) 0.99f else -1f }
        val guard = guard()
        assertArrayEquals(samples, run(guard, samples), 0f)
        assertTrue(guard.isTransparent)
    }

    @Test
    fun oversAreLimitedInsteadOfClipped() {
        val samples = FloatArray(2_000) { index -> if (index == 100 || index == 101) 1.6f else 0.5f }
        val output = run(guard(), samples)
        assertTrue(output.all { it in -1f..1f })
        assertEquals(1f, output[100], 1e-6f)
        assertTrue(output[102] < 0.5f)
        assertTrue(output.last() > output[102])
    }

    @Test
    fun disabledGuardAndIntegerPcmPassThrough() {
        val samples = floatArrayOf(1.5f, -1.5f)
        assertArrayEquals(samples, run(guard(enabled = false), samples), 0f)
        val integer = FloatPeakGuard { true }.apply {
            configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        }
        val bytes = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder()).apply {
            putInt(0x7FFF7FFF)
            putInt(0x80008000.toInt())
            flip()
        }
        integer.queueInput(bytes)
        assertEquals(8, integer.getOutput().remaining())
    }

    @Test
    fun outputKeepsTheLittleEndianOrderTheAudioSinkRequires() {
        val integer = FloatPeakGuard { true }.apply {
            configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_24BIT))
        }
        integer.queueInput(ByteBuffer.allocateDirect(6).order(ByteOrder.LITTLE_ENDIAN))
        assertEquals(ByteOrder.LITTLE_ENDIAN, integer.getOutput().order())

        val float = guard()
        float.queueInput(buffer(floatArrayOf(1.5f, -1.5f)))
        assertEquals(ByteOrder.nativeOrder(), float.getOutput().order())
    }
}

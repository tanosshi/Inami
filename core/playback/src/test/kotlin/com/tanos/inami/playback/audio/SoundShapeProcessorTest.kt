package com.tanos.inami.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import com.tanos.inami.model.ReverbSpace
import com.tanos.inami.model.SoundShape
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundShapeProcessorTest {
    private var shape = SoundShape()
    private val processor = SoundShapeProcessor { shape }

    @Test
    fun `a neutral shape leaves samples untouched`() {
        start()
        val input = tone(440.0, 0.5f, 0.3f)
        assertArrayEquals(input, run(input), 0f)
        assertTrue(processor.isTransparent)
    }

    @Test
    fun `mono puts the same sound in both ears`() {
        shape = SoundShape(mono = true)
        start()
        val out = run(tone(440.0, 0.6f, 0f))
        for (frame in 0 until out.size / 2) assertEquals(out[frame * 2], out[frame * 2 + 1], 0f)
        assertEquals(0.3f, peak(out, 0), 0.01f)
    }

    @Test
    fun `balance turns down only the other side`() {
        shape = SoundShape(balance = 50)
        start()
        val out = run(tone(440.0, 0.5f, 0.5f))
        assertEquals(0.25f, peak(out, 0), 0.01f)
        assertEquals(0.5f, peak(out, 1), 0.01f)
    }

    @Test
    fun `bass boost lifts the low end and leaves the voice range alone`() {
        shape = SoundShape(bassPercent = 100)
        start()
        val low = rms(run(tone(35.0, 0.1f, 0.1f))) / rms(tone(35.0, 0.1f, 0.1f))
        start()
        val high = rms(run(tone(3_000.0, 0.1f, 0.1f))) / rms(tone(3_000.0, 0.1f, 0.1f))
        assertTrue("low $low", low > 2.8)
        assertEquals(1.0, high, 0.05)
    }

    @Test
    fun `loud bass never goes over full scale`() {
        shape = SoundShape(bassPercent = 100)
        start()
        val out = run(tone(50.0, 0.95f, 0.95f))
        assertTrue(out.all { abs(it) <= 1f })
    }

    @Test
    fun `reverb rings on after the sound and dies away`() {
        for (space in listOf(ReverbSpace.ROOM, ReverbSpace.HALL, ReverbSpace.CATHEDRAL)) {
            shape = SoundShape(reverb = space, reverbPercent = 100)
            start()
            run(tone(440.0, 0.5f, 0.5f))
            val after = rms(run(FloatArray(RATE / 5 * 2)))
            repeat(9) { run(FloatArray(RATE * 2)) }
            val later = rms(run(FloatArray(RATE / 5 * 2)))
            assertTrue("$space after $after", after > 0.01 && after < 0.6)
            assertTrue("$space later $later", later < after / 50)
        }
    }

    @Test
    fun `a change glides in without a jump and ends untouched again`() {
        start()
        val flat = FloatArray(RATE / 2 * 2) { 0.5f }
        run(flat)
        shape = SoundShape(balance = 100)
        val out = run(flat)
        for (frame in 1 until out.size / 2) assertTrue(abs(out[frame * 2] - out[frame * 2 - 2]) < 0.002f)
        shape = SoundShape()
        assertFalse(processor.isTransparent)
        run(flat)
        run(flat)
        assertTrue(processor.isTransparent)
        assertArrayEquals(flat, run(flat), 0f)
    }

    private fun start() {
        processor.configure(AudioFormat(RATE, 2, C.ENCODING_PCM_FLOAT))
        processor.flush()
    }

    private fun tone(hz: Double, left: Float, right: Float) = FloatArray(RATE * 2) { index ->
        val value = sin(2 * PI * hz * (index / 2) / RATE).toFloat()
        if (index % 2 == 0) value * left else value * right
    }

    private fun run(samples: FloatArray): FloatArray {
        val input = ByteBuffer.allocateDirect(samples.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach(input::putFloat)
        input.flip()
        processor.queueInput(input)
        val out = processor.output.order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(out.remaining() / 4) { out.float }
    }

    private fun peak(samples: FloatArray, channel: Int) =
        (samples.size / 4 until samples.size / 2).maxOf { abs(samples[it * 2 + channel]) }

    private fun rms(samples: FloatArray) = sqrt(samples.sumOf { (it * it).toDouble() } / samples.size)

    private companion object {
        const val RATE = 44_100
    }
}

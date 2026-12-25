package com.tanos.inami.playback.audio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SilenceSkipperTest {
    private val encodings = listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT)

    private fun skipper(encoding: Int = C.ENCODING_PCM_16BIT) = SilenceSkipper().apply {
        enabled = true
        configure(encoding, CHANNELS, RATE)
    }

    /** Parts of a song in milliseconds: true is a tone, false is silence with a little dither. */
    private fun song(vararg parts: Pair<Boolean, Int>): FloatArray {
        val samples = ArrayList<Float>()
        for ((sound, ms) in parts) {
            repeat(ms * RATE / 1_000) { frame ->
                val value = if (sound) 0.5f * sin(2 * PI * 441 * (frame + 10) / RATE).toFloat() else if (frame % 2 == 0) 0.0003f else -0.0003f
                repeat(CHANNELS) { samples += value }
            }
        }
        return samples.toFloatArray()
    }

    private fun encode(samples: FloatArray, encoding: Int): ByteArray {
        val bytes = ByteBuffer.allocate(samples.size * pcmBytesPerSample(encoding)).order(ByteOrder.LITTLE_ENDIAN)
        for (sample in samples) {
            when (encoding) {
                C.ENCODING_PCM_16BIT -> bytes.putShort((sample * 32_767).roundToInt().toShort())
                C.ENCODING_PCM_24BIT -> (sample * 8_388_607).roundToInt().let {
                    bytes.put(it.toByte()).put((it shr 8).toByte()).put((it shr 16).toByte())
                }
                C.ENCODING_PCM_32BIT -> bytes.putInt((sample * 2_147_483_000.0).toInt())
                else -> bytes.putFloat(sample)
            }
        }
        return bytes.array()
    }

    private class Played(val bytes: ByteArray, val copies: Int) {
        fun ms(encoding: Int) = bytes.size * 1_000L / (pcmBytesPerSample(encoding) * CHANNELS) / RATE
    }

    /** Feeds [samples] in buffers of [bufferFrames] and checks that the output is one unbroken stream. */
    private fun SilenceSkipper.play(samples: FloatArray, encoding: Int, bufferFrames: Int = 1_000): Played {
        val bytes = encode(samples, encoding)
        val frameBytes = pcmBytesPerSample(encoding) * CHANNELS
        val out = java.io.ByteArrayOutputStream()
        var copies = 0
        var offset = 0
        while (offset < bytes.size) {
            val size = minOf(bufferFrames * frameBytes, bytes.size - offset)
            val input = ByteBuffer.allocateDirect(size).order(ByteOrder.LITTLE_ENDIAN)
            input.put(bytes, offset, size).flip()
            val result = process(input, offset / frameBytes * 1_000_000L / RATE)
            val expectedUs = out.size() / frameBytes * 1_000_000L / RATE
            if (result.hasRemaining()) assertTrue("gap at $offset", abs(expectedUs - outputTimeUs) <= 3)
            if (result !== input) copies++
            out.write(ByteArray(result.remaining()).also(result::get))
            offset += size
        }
        return Played(out.toByteArray(), copies)
    }

    @Test
    fun `long silence shrinks to about a second at every bit depth`() {
        for (encoding in encodings) {
            val samples = song(true to 500, false to 6_000, true to 500)
            val played = skipper(encoding).play(samples, encoding)

            assertEquals(500 + 1_100 + 500L, played.ms(encoding))
            val original = encode(samples, encoding)
            val tone = 500 * RATE / 1_000 * pcmBytesPerSample(encoding) * CHANNELS
            assertTrue(original.copyOf(tone).contentEquals(played.bytes.copyOf(tone)))
            assertTrue(original.takeLast(tone).toByteArray().contentEquals(played.bytes.takeLast(tone).toByteArray()))
        }
    }

    @Test
    fun `pauses under a second and quiet music are left alone, without a copy`() {
        val samples = song(true to 300, false to 950, true to 300, false to 80, true to 300)
        val played = skipper().play(samples, C.ENCODING_PCM_16BIT)
        assertTrue(encode(samples, C.ENCODING_PCM_16BIT).contentEquals(played.bytes))
        assertEquals(0, played.copies)

        val quiet = FloatArray(RATE * CHANNELS * 4) { 0.004f * sin(it / 9.0).toFloat() }
        assertTrue(encode(quiet, C.ENCODING_PCM_16BIT).contentEquals(skipper().play(quiet, C.ENCODING_PCM_16BIT).bytes))
    }

    @Test
    fun `a pause just over a second comes back whole`() {
        val samples = song(true to 200, false to 1_080, true to 200)
        assertTrue(encode(samples, C.ENCODING_PCM_16BIT).contentEquals(skipper().play(samples, C.ENCODING_PCM_16BIT).bytes))
    }

    @Test
    fun `the size of the buffers makes no difference`() {
        val samples = song(false to 3_000, true to 400, false to 2_500, true to 30, false to 4_000, true to 200)
        val lengths = listOf(64, 1_152, 4_096, 65_536).map { skipper().play(samples, C.ENCODING_PCM_16BIT, it).bytes.size }
        assertEquals(1, lengths.toSet().size)
        val frames = lengths.first() / 4
        assertEquals(3 * 1_100 + 400 + 30 + 200L, frames * 1_000L / RATE)
    }

    @Test
    fun `switching off gives the held silence back and touches nothing afterwards`() {
        val skipper = skipper()
        skipper.play(song(true to 200, false to 3_000), C.ENCODING_PCM_16BIT)
        skipper.enabled = false
        val rest = song(false to 3_000, true to 200)
        val input = ByteBuffer.wrap(encode(rest, C.ENCODING_PCM_16BIT)).order(ByteOrder.LITTLE_ENDIAN)
        val inputSize = input.remaining()

        assertEquals(inputSize + (RATE / 10) * 4, skipper.process(input, 3_200_000).remaining())
        assertSame(input, skipper.process(input, 6_400_000))
    }

    @Test
    fun `the position jumps where the silence begins and is exact when sound returns`() {
        val skipper = skipper()
        skipper.play(song(true to 500, false to 6_000, true to 500), C.ENCODING_PCM_16BIT)

        assertEquals(400_000L, skipper.mediaPositionUs(400_000))
        assertFalse(skipper.takeJump())
        val skippedUs = 6_000_000L - 1_100_000L
        assertEquals(500_000 + skippedUs, skipper.mediaPositionUs(500_000), 3)
        assertTrue(skipper.takeJump())
        assertFalse(skipper.takeJump())
        assertEquals(6_500_000L, skipper.mediaPositionUs(1_600_000), 3)
        assertEquals(7_000_000L, skipper.mediaPositionUs(2_100_000), 3)
    }

    @Test
    fun `the position moves on while silence is still being left out`() {
        var now = 0L
        val skipper = SilenceSkipper { now }.apply {
            enabled = true
            configure(C.ENCODING_PCM_16BIT, CHANNELS, RATE)
        }
        val minute = ByteBuffer.wrap(encode(song(false to 10_000), C.ENCODING_PCM_16BIT)).order(ByteOrder.LITTLE_ENDIAN)
        skipper.process(minute, 0)
        // A player that waits here forever would never load the rest of the song.
        assertEquals(8_900_000L, skipper.mediaPositionUs(0), 3)
        now = 1
        assertTrue(skipper.takeJump())
        skipper.process(minute.duplicate().order(ByteOrder.LITTLE_ENDIAN), 10_000_000)
        assertEquals(18_900_000L, skipper.mediaPositionUs(0), 3)
        assertFalse(skipper.takeJump())
        now = 600_000_000
        assertTrue(skipper.takeJump())
    }

    @Test
    fun `a new sample rate in the middle of a silence keeps the time right`() {
        val skipper = skipper()
        skipper.play(song(true to 1_000, false to 4_000), C.ENCODING_PCM_16BIT)
        skipper.configure(C.ENCODING_PCM_FLOAT, CHANNELS, 2 * RATE)
        val next = FloatArray(2 * RATE * CHANNELS * 2) { index -> if (index < 2 * RATE * CHANNELS) 0f else 0.5f }
        val input = ByteBuffer.wrap(encode(next, C.ENCODING_PCM_FLOAT)).order(ByteOrder.LITTLE_ENDIAN)
        val result = skipper.process(input, 5_000_000)

        assertEquals(1_100L, result.remaining() * 1_000L / 8 / (2 * RATE))
        assertEquals(2_000_000L, skipper.outputTimeUs, 3)
        assertEquals(6_000_000L, skipper.mediaPositionUs(2_100_000), 3)
    }

    @Test
    fun `a flush starts over`() {
        val skipper = skipper()
        skipper.play(song(true to 500, false to 6_000, true to 500), C.ENCODING_PCM_16BIT)
        skipper.mediaPositionUs(9_000_000)
        skipper.flush()
        assertEquals(30_000_000L, skipper.mediaPositionUs(30_000_000))
        assertFalse(skipper.takeJump())
        assertEquals(30_000_000L, skipper.sinkTimeUs(30_000_000))
    }

    /** A sink that has played everything it was given. */
    private class PlayedOutSink {
        var writtenBytes = 0
        var configuredRate = 0
        var skipSilenceCalls = 0
        var listener: AudioSink.Listener? = null
        val sink = Proxy.newProxyInstance(AudioSink::class.java.classLoader, arrayOf(AudioSink::class.java)) { _, method, args ->
            when (method.name) {
                "setListener" -> { listener = args[0] as AudioSink.Listener; null }
                "configure" -> { configuredRate = (args[0] as Format).sampleRate; null }
                "handleBuffer" -> {
                    val buffer = args[0] as ByteBuffer
                    assertTrue(abs(writtenBytes / 4 * 1_000_000L / RATE - args[1] as Long) <= 3)
                    writtenBytes += buffer.remaining()
                    buffer.position(buffer.limit())
                    true
                }
                "getCurrentPositionUs" -> writtenBytes / 4 * 1_000_000L / RATE
                "setSkipSilenceEnabled" -> { skipSilenceCalls++; null }
                "isEnded" -> true
                "hasPendingData", "equals" -> false
                "hashCode" -> 0
                "toString" -> "PlayedOutSink"
                else -> null
            }
        } as AudioSink
    }

    @Test
    fun `the sink skips by itself, reports the jump and ends at the end of the song`() {
        val delegate = PlayedOutSink()
        val sink = DspAudioSink(delegate.sink, listOf(GainAudioProcessor()))
        var skipped = 0
        val settings = mutableListOf<Boolean>()
        sink.setListener(
            object : AudioSink.Listener {
                override fun onPositionDiscontinuity() = Unit
                override fun onUnderrun(bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) = Unit
                override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) { settings += skipSilenceEnabled }
                override fun onSilenceSkipped() { skipped++ }
            },
        )
        sink.setSkipSilenceEnabled(true)
        // The delegate keeps saying that its own skipping is off, which must not reach the player.
        delegate.listener!!.onSkipSilenceEnabledChanged(false)
        assertEquals(listOf(true), settings)
        assertTrue(sink.skipSilenceEnabled)
        assertEquals(0, delegate.skipSilenceCalls)

        sink.configure(
            Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setPcmEncoding(C.ENCODING_PCM_16BIT)
                .setSampleRate(RATE).setChannelCount(CHANNELS).build(),
            0,
            null,
        )
        val bytes = encode(song(true to 1_000, false to 5_000), C.ENCODING_PCM_16BIT)
        for (offset in bytes.indices step 4_000) {
            val size = minOf(4_000, bytes.size - offset)
            val input = ByteBuffer.wrap(bytes.copyOfRange(offset, offset + size)).order(ByteOrder.LITTLE_ENDIAN)
            assertTrue(sink.handleBuffer(input, offset / 4 * 1_000_000L / RATE, 1))
            assertFalse(input.hasRemaining())
        }
        sink.playToEndOfStream()

        assertEquals(2_000L, delegate.writtenBytes / 4 * 1_000L / RATE)
        // The player stops asking once the sink has ended, so the end has to be reached before that.
        assertFalse(sink.isEnded)
        assertEquals(6_000_000L, sink.getCurrentPositionUs(true), 3)
        assertEquals(1, skipped)
        assertTrue(sink.isEnded)
    }

    private fun assertEquals(expected: Long, actual: Long, tolerance: Long) =
        assertTrue("expected $expected but was $actual", abs(expected - actual) <= tolerance)

    private companion object {
        const val RATE = 44_100
        const val CHANNELS = 2
    }
}

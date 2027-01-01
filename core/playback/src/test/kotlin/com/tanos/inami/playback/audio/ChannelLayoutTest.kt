package com.tanos.inami.playback.audio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelLayoutTest {
    private class RecordingSink {
        var channels = 0
        var refuse = 0
        val received = mutableListOf<ShortArray>()
        val sink = Proxy.newProxyInstance(AudioSink::class.java.classLoader, arrayOf(AudioSink::class.java)) { _, method, args ->
            when (method.name) {
                "configure" -> { channels = (args[0] as Format).channelCount; null }
                "handleBuffer" -> if (refuse-- > 0) {
                    false
                } else {
                    val buffer = args[0] as ByteBuffer
                    val samples = ShortArray(buffer.remaining() / 2)
                    buffer.asShortBuffer().get(samples)
                    buffer.position(buffer.limit())
                    received += samples
                    true
                }
                "hasPendingData", "isEnded" -> false
                else -> null
            }
        } as AudioSink
    }

    private fun pcm16(vararg samples: Int): ByteBuffer =
        ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder()).apply {
            samples.forEach { putShort(it.toShort()) }
            flip()
        }

    private fun play(mask: Long, vararg frame: Int): Pair<Int, List<Int>> {
        val target = RecordingSink()
        val sink = ChannelLayoutSink(target.sink)
        sink.sourceMask = mask
        sink.configure(Util.getPcmFormat(C.ENCODING_PCM_16BIT, frame.size, 48_000), 0, null)
        assertTrue(sink.handleBuffer(pcm16(*frame), 0, 1))
        return target.channels to target.received.single().map(Short::toInt)
    }

    @Test
    fun dolbyFourPointZeroKeepsItsCentreAndSplitsTheBackSpeaker() {
        assertEquals(6 to listOf(100, 200, 300, 0, 707, 707), play(0x107, 100, 200, 300, 1_000))
    }

    @Test
    fun uncommonLayoutsReachTheRightSpeakers() {
        assertEquals(6 to listOf(100, 200, 0, 0, 707, 707), play(0x103, 100, 200, 1_000))
        assertEquals(6 to listOf(100, 200, 0, 300, 0, 0), play(0x00B, 100, 200, 300))
        assertEquals(6 to listOf(1, 2, 3, 4, 0, 0), play(0x00F, 1, 2, 3, 4))
        assertEquals(6 to listOf(1, 2, 3, 4, 707, 707), play(0x10F, 1, 2, 3, 4, 1_000))
        assertEquals(6 to listOf(1, 2, 0, 3, 4, 5), play(0x60B, 1, 2, 3, 4, 5))
        // 6.0, 6.1 with back speakers, and 7.0
        assertEquals(7 to listOf(1, 2, 3, 0, 4, 5, 6), play(0x707, 1, 2, 3, 4, 5, 6))
        assertEquals(7 to listOf(1, 2, 3, 4, 7, 5, 6), play(0x13F, 1, 2, 3, 4, 5, 6, 7))
        assertEquals(8 to listOf(1, 2, 3, 0, 4, 5, 6, 7), play(0x637, 1, 2, 3, 4, 5, 6, 7))
    }

    @Test
    fun commonAndUnknownLayoutsPassUntouched() {
        val common = listOf(0x4L to 1, 0x3L to 2, 0x7L to 3, 0x33L to 4, 0x603L to 4, 0x37L to 5, 0x607L to 5, 0x3FL to 6, 0x60FL to 6, 0x70FL to 7, 0x63FL to 8)
        for ((mask, channels) in common) assertNull(ChannelLayout.remapFor(mask, channels))
        assertNull(ChannelLayout.remapFor(0, 4))
        assertNull("mask and count disagree", ChannelLayout.remapFor(0x107, 6))
        assertNull("wide 7.1", ChannelLayout.remapFor(0xFF, 8))
        assertNull("height speakers", ChannelLayout.remapFor(0x5003, 4))
        assertEquals(4 to listOf(1, 2, 3, 4), play(0x33, 1, 2, 3, 4))
    }

    @Test
    fun androidMasksNameTheSameSpeakers() {
        assertEquals(0x107L, ChannelLayout.fromAndroidMask(0x41C))
        assertEquals(0x33L, ChannelLayout.fromAndroidMask(0xCC))
        assertEquals(0x63FL, ChannelLayout.fromAndroidMask(0x18FC))
    }

    @Test
    fun everySampleSizeIsScaledCorrectly() {
        val remap = checkNotNull(ChannelLayout.remapFor(0x107, 4))
        val floats = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).putFloat(0.1f).putFloat(0.2f).putFloat(0.3f).putFloat(-1f)
        val out = ByteArray(24)
        remap.remap(floats.array(), out, 1, 4, float = true)
        val result = FloatArray(6).also { ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it) }
        assertArrayEquals(floatArrayOf(0.1f, 0.2f, 0.3f, 0f, -0.70710677f, -0.70710677f), result, 1e-6f)

        val packed = byteArrayOf(1, 0, 0, 2, 0, 0, 3, 0, 0, 0, 0, 0x80.toByte())
        val out24 = ByteArray(18)
        remap.remap(packed, out24, 1, 3, float = false)
        val value = (out24[12].toInt() and 0xff) or ((out24[13].toInt() and 0xff) shl 8) or (out24[14].toInt() shl 16)
        assertEquals(-5_931_642, value)
    }

    @Test
    fun refusedBufferIsOfferedAgainAndOnlyThenConsumed() {
        val target = RecordingSink().apply { refuse = 2 }
        val sink = ChannelLayoutSink(target.sink)
        sink.sourceMask = 0x107
        sink.configure(Util.getPcmFormat(C.ENCODING_PCM_16BIT, 4, 48_000), 0, null)
        val buffer = pcm16(1, 2, 3, 0, 5, 6, 7, 0)
        assertFalse(sink.handleBuffer(buffer, 0, 1))
        assertFalse(sink.handleBuffer(buffer, 0, 1))
        assertEquals(16, buffer.remaining())
        assertTrue(sink.handleBuffer(buffer, 0, 1))
        assertEquals(0, buffer.remaining())
        assertEquals(listOf<Short>(1, 2, 3, 0, 0, 0, 5, 6, 7, 0, 0, 0), target.received.single().toList())
    }

    @Test
    fun undecodedStreamsAreNotTouched() {
        val target = RecordingSink()
        val sink = ChannelLayoutSink(target.sink)
        sink.sourceMask = 0x107
        sink.configure(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AC3).setChannelCount(4).setSampleRate(48_000).build(), 0, null)
        assertEquals(4, target.channels)
    }
}

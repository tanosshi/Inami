package com.tanos.inami.playback.audio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DspAudioSinkTest {
    /** Accepts buffers from the [acceptCalls]-th handleBuffer call onwards. */
    private class RecordingSink(val acceptCalls: Int = 1) {
        var configuredEncoding = C.ENCODING_INVALID
        val received = mutableListOf<Pair<ByteArray, Long>>()
        var handleCalls = 0

        val sink: AudioSink = Proxy.newProxyInstance(
            AudioSink::class.java.classLoader,
            arrayOf(AudioSink::class.java),
        ) { _, method, args ->
            when (method.name) {
                "configure" -> {
                    configuredEncoding = (args[0] as Format).pcmEncoding
                    null
                }
                "handleBuffer" -> {
                    handleCalls++
                    if (handleCalls < acceptCalls) {
                        false
                    } else {
                        val buffer = args[0] as ByteBuffer
                        received += ByteArray(buffer.remaining()).also(buffer::get) to args[1] as Long
                        true
                    }
                }
                "hasPendingData", "isEnded", "equals" -> false
                "hashCode" -> 0
                "toString" -> "RecordingSink"
                else -> null
            }
        } as AudioSink
    }

    private fun pcm24Format(): Format = Format.Builder()
        .setSampleMimeType(MimeTypes.AUDIO_RAW)
        .setPcmEncoding(C.ENCODING_PCM_24BIT)
        .setSampleRate(96_000)
        .setChannelCount(2)
        .build()

    @Test
    fun neutralChain_delivers24BitUntouchedAtSourceDepth() {
        val delegate = RecordingSink()
        val gain = GainAudioProcessor()
        val sink = DspAudioSink(delegate.sink, listOf(gain))
        sink.configure(pcm24Format(), 0, null)
        val samples = byteArrayOf(0x01, 0x02, 0x83.toByte(), 0x7F, 0x00, 0x80.toByte())

        assertTrue(sink.handleBuffer(ByteBuffer.wrap(samples), 1_234L, 1))

        assertEquals(C.ENCODING_PCM_24BIT, delegate.configuredEncoding)
        assertEquals(samples.toList(), delegate.received.single().first.toList())
        assertEquals(1_234L, delegate.received.single().second)
    }

    @Test
    fun partialDelegateConsumption_retriesSameProcessedBuffer() {
        val delegate = RecordingSink(acceptCalls = 2)
        val sink = DspAudioSink(delegate.sink, listOf(GainAudioProcessor()))
        sink.configure(pcm24Format(), 0, null)
        val input = ByteBuffer.wrap(byteArrayOf(1, 2, 3, 4, 5, 6))

        assertFalse(sink.handleBuffer(input, 0L, 1))
        assertTrue(sink.hasPendingData())
        assertTrue(sink.handleBuffer(input, 0L, 1))

        assertEquals(listOf<Byte>(1, 2, 3, 4, 5, 6), delegate.received.single().first.toList())
    }
}

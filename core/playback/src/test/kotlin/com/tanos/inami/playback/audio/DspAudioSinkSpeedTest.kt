package com.tanos.inami.playback.audio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.audio.AudioSink
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DspAudioSinkSpeedTest {
    /** Like Media3's own sink: speed works for 16-bit sound and is silently dropped for everything deeper. */
    private class StretchingSink {
        val encodings = mutableListOf<Int>()
        var parameters: PlaybackParameters = PlaybackParameters.DEFAULT
        val samples = mutableListOf<Short>()
        var writtenBytes = 0
        val sink = Proxy.newProxyInstance(AudioSink::class.java.classLoader, arrayOf(AudioSink::class.java)) { _, method, args ->
            when (method.name) {
                "configure" -> { encodings += (args[0] as Format).pcmEncoding; null }
                "setPlaybackParameters" -> { parameters = args[0] as PlaybackParameters; null }
                "getPlaybackParameters" -> parameters
                "handleBuffer" -> {
                    if (encodings.last() != C.ENCODING_PCM_16BIT) parameters = PlaybackParameters.DEFAULT
                    val buffer = args[0] as ByteBuffer
                    writtenBytes += buffer.remaining()
                    while (encodings.last() == C.ENCODING_PCM_16BIT && buffer.hasRemaining()) samples += buffer.short
                    buffer.position(buffer.limit())
                    true
                }
                "hasPendingData", "isEnded", "equals" -> false
                "hashCode" -> 0
                "toString" -> "StretchingSink"
                else -> null
            }
        } as AudioSink
    }

    private val delegate = StretchingSink()
    private val sink = DspAudioSink(delegate.sink, listOf(GainAudioProcessor()))
    private val faster = PlaybackParameters(1.5f, 1f)

    private fun configure(encoding: Int) = sink.configure(
        Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setPcmEncoding(encoding)
            .setSampleRate(48_000).setChannelCount(2).build(),
        0,
        null,
    )

    private fun play(): Boolean {
        val input = ByteBuffer.allocateDirect(FRAMES * 8).order(ByteOrder.LITTLE_ENDIAN)
        repeat(FRAMES * 2) { input.putFloat(0.5f) }
        input.flip()
        // The renderer offers the same buffer again until the sink takes it.
        var tries = 0
        while (!sink.handleBuffer(input, 0L, 1)) if (++tries > 3) return false
        return true
    }

    @Test
    fun `speed set while a song plays switches to a format that can be stretched, and back`() {
        configure(C.ENCODING_PCM_FLOAT)
        assertTrue(play())
        assertEquals(listOf(C.ENCODING_PCM_FLOAT), delegate.encodings)
        assertFalse(sink.isStretching)

        sink.setPlaybackParameters(faster)
        assertEquals(faster, sink.playbackParameters)
        assertTrue(play())
        assertEquals(C.ENCODING_PCM_16BIT, delegate.encodings.last())
        assertEquals(faster, delegate.parameters)
        assertEquals(FRAMES * 2, delegate.samples.size)
        assertTrue(delegate.samples.all { it.toInt() in 16_380..16_388 })

        sink.setPlaybackParameters(PlaybackParameters.DEFAULT)
        assertTrue(play())
        assertEquals(C.ENCODING_PCM_FLOAT, delegate.encodings.last())
        assertEquals(3, delegate.encodings.size)
    }

    @Test
    fun `speed survives a song in another format`() {
        sink.setPlaybackParameters(faster)
        configure(C.ENCODING_PCM_FLOAT)
        assertTrue(play())
        configure(C.ENCODING_PCM_24BIT)
        assertEquals(listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT), delegate.encodings)
        assertEquals(faster, delegate.parameters)
    }

    @Test
    fun `another speed needs no new format`() {
        sink.setPlaybackParameters(faster)
        configure(C.ENCODING_PCM_FLOAT)
        assertTrue(play())
        val slower = PlaybackParameters(0.75f, 1.2f)
        sink.setPlaybackParameters(slower)
        assertEquals(slower, delegate.parameters)
        assertTrue(play())
        assertEquals(1, delegate.encodings.size)
    }

    private companion object {
        const val FRAMES = 480
    }
}

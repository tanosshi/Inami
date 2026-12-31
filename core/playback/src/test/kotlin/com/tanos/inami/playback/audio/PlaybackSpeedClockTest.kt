package com.tanos.inami.playback.audio

import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

/** Runs Media3's real sink, because it is its clock that has to follow the speed. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackSpeedClockTest {
    private var output: FakeOutput? = null
    private var nextTimeUs = 0L
    private var current = buffer()

    private val provider = object : AudioOutputProvider {
        override fun getFormatSupport(formatConfig: AudioOutputProvider.FormatConfig) =
            AudioOutputProvider.FormatSupport.Builder()
                .setFormatSupportLevel(AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY).build()

        override fun getOutputConfig(formatConfig: AudioOutputProvider.FormatConfig) = AudioOutputProvider.OutputConfig.Builder()
            .setEncoding(formatConfig.format.pcmEncoding)
            .setSampleRate(formatConfig.format.sampleRate)
            .setChannelMask(Util.getAudioTrackChannelConfig(formatConfig.format.channelCount))
            .setBufferSize(CAPACITY_FRAMES * CHANNELS * pcmBytesPerSample(formatConfig.format.pcmEncoding))
            .setAudioAttributes(AudioAttributes.DEFAULT)
            .build()

        override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput =
            FakeOutput(CHANNELS * pcmBytesPerSample(config.encoding)).also { output = it }.audioOutput

        override fun addListener(listener: AudioOutputProvider.Listener) = Unit
        override fun removeListener(listener: AudioOutputProvider.Listener) = Unit
        override fun release() = Unit
    }

    private fun sink(): DspAudioSink {
        val stretcher = SonicAudioProcessor()
        val media3 = DefaultAudioSink.Builder(RuntimeEnvironment.getApplication())
            .setEnableFloatOutput(true)
            .setAudioProcessorChain(
                DefaultAudioSink.DefaultAudioProcessorChain(emptyArray(), SilenceSkippingAudioProcessor(), stretcher),
            )
            .setAudioOutputProvider(provider).build()
        return DspAudioSink(media3, listOf(GainAudioProcessor()), stretcher = stretcher).apply {
            setListener(object : AudioSink.Listener {
                override fun onPositionDiscontinuity() = Unit
                override fun onUnderrun(bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) = Unit
                override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) = Unit
            })
            configure(
                Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setPcmEncoding(C.ENCODING_PCM_FLOAT)
                    .setSampleRate(RATE).setChannelCount(CHANNELS).build(),
                0,
                null,
            )
            play()
        }
    }

    private fun buffer(): ByteBuffer =
        ByteBuffer.allocateDirect(BUFFER_FRAMES * CHANNELS * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)

    /** Feeds the sink every 10 ms like the renderer does. Returns how far its clock went and its biggest step. */
    private fun AudioSink.play(durationMs: Int): Progress {
        val startUs = getCurrentPositionUs(false)
        var lastUs = startUs
        var biggestStepUs = 0L
        repeat(durationMs / TURN_MS) {
            var room = true
            while (room) {
                room = handleBuffer(current, nextTimeUs, 1)
                if (room) {
                    nextTimeUs += BUFFER_FRAMES * C.MICROS_PER_SECOND / RATE
                    current = buffer()
                }
            }
            output?.playFor(RATE * TURN_MS / 1_000)
            ShadowSystemClock.advanceBy(Duration.ofMillis(TURN_MS.toLong()))
            val nowUs = getCurrentPositionUs(false)
            if (nowUs != AudioSink.CURRENT_POSITION_NOT_SET && lastUs != AudioSink.CURRENT_POSITION_NOT_SET) {
                biggestStepUs = maxOf(biggestStepUs, abs(nowUs - lastUs))
            }
            if (nowUs != AudioSink.CURRENT_POSITION_NOT_SET) lastUs = nowUs
        }
        return Progress((lastUs - startUs) / 1_000, biggestStepUs / 1_000)
    }

    private class Progress(val movedMs: Long, val biggestStepMs: Long)

    @Test
    fun `the clock runs at normal speed again after slower playback`() {
        val sink = sink()
        sink.play(1_000)
        sink.setPlaybackParameters(PlaybackParameters(0.75f))
        sink.play(1_000)
        val slow = sink.play(4_000).movedMs
        assertTrue("slowed down it moved $slow ms", slow in 2_900L..3_100L)

        sink.setPlaybackParameters(PlaybackParameters.DEFAULT)
        val step = sink.play(1_000).biggestStepMs
        assertTrue("the change made it jump $step ms", step < 150)
        val normal = sink.play(4_000).movedMs
        assertTrue("at normal speed it moved $normal ms", normal in 3_980L..4_020L)
    }

    @Test
    fun `also after a seek and when the speed is changed again`() {
        val sink = sink()
        sink.setPlaybackParameters(PlaybackParameters(1.5f))
        sink.play(2_000)
        sink.setPlaybackParameters(PlaybackParameters.DEFAULT)
        sink.flush()
        current = buffer()
        nextTimeUs = 60_000_000
        sink.play(500)
        val normal = sink.play(2_000).movedMs
        assertTrue("after a seek it moved $normal ms", normal in 1_980L..2_020L)

        sink.setPlaybackParameters(PlaybackParameters(1.5f))
        sink.play(1_000)
        val fast = sink.play(2_000).movedMs
        assertTrue("sped up it moved $fast ms", fast in 2_900L..3_100L)
    }

    /** Takes sound until its buffer is full and plays it as the test's clock moves. */
    private class FakeOutput(private val bytesPerFrame: Int) {
        private var written = 0L
        private var played = 0L
        private var playing = false

        val audioOutput = Proxy.newProxyInstance(AudioOutput::class.java.classLoader, arrayOf(AudioOutput::class.java)) { _, method, args ->
            when (method.name) {
                "play" -> { playing = true; null }
                "pause" -> { playing = false; null }
                "write" -> write(args[0] as ByteBuffer)
                "getPositionUs" -> played * C.MICROS_PER_SECOND / RATE
                "getSampleRate" -> RATE
                "getBufferSizeInFrames" -> CAPACITY_FRAMES.toLong()
                "getAudioSessionId" -> 1
                "getPlaybackParameters" -> PlaybackParameters.DEFAULT
                "isOffloadedPlayback", "isStalled" -> false
                else -> null
            }
        } as AudioOutput

        fun playFor(frames: Int) {
            if (playing) played = minOf(written, played + frames)
        }

        private fun write(buffer: ByteBuffer): Boolean {
            val frames = minOf(CAPACITY_FRAMES - (written - played), buffer.remaining().toLong() / bytesPerFrame).toInt()
            written += frames
            buffer.position(buffer.position() + frames * bytesPerFrame)
            return !buffer.hasRemaining()
        }
    }

    private companion object {
        const val RATE = 48_000
        const val CHANNELS = 2
        const val BUFFER_FRAMES = 1_024
        const val CAPACITY_FRAMES = 12_000
        const val TURN_MS = 10
    }
}

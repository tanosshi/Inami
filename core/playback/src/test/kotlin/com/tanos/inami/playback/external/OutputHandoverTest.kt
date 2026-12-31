package com.tanos.inami.playback.external

import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.tanos.inami.externalaudio.ExternalAudioError
import com.tanos.inami.externalaudio.ExternalAudioStream
import com.tanos.inami.externalaudio.ExternalAudioStreamException
import com.tanos.inami.externalaudio.UsbDirectStreamStats
import com.tanos.inami.playback.audio.DspAudioSink
import com.tanos.inami.playback.audio.GainAudioProcessor
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

/** Runs Media3's real sink over a pretend DAC and a pretend phone, because the hand-over depends on how it waits. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OutputHandoverTest {
    private val dac = FakeStream()
    private val phone = FakeStream()
    private var route = DAC
    private var engineFails = false

    private val provider = object : AudioOutputProvider {
        override fun getFormatSupport(formatConfig: AudioOutputProvider.FormatConfig) =
            AudioOutputProvider.FormatSupport.Builder()
                .setFormatSupportLevel(AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY).build()

        override fun getOutputConfig(formatConfig: AudioOutputProvider.FormatConfig) = AudioOutputProvider.OutputConfig.Builder()
            .setEncoding(formatConfig.format.pcmEncoding)
            .setSampleRate(formatConfig.format.sampleRate)
            .setChannelMask(Util.getAudioTrackChannelConfig(formatConfig.format.channelCount))
            .setBufferSize(BYTES_PER_FRAME * CAPACITY_FRAMES)
            .setAudioAttributes(AudioAttributes.DEFAULT)
            // Media3 keeps an output whose config didn't change; the route is what differs here.
            .setAudioSessionId(route.toInt() + 1)
            .build()

        override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput {
            val stream = if (route == DAC) dac else phone
            return UsbDirectAudioOutput(stream, false, false, null, CoroutineScope(Dispatchers.Unconfined)) { engineFails }
        }

        override fun addListener(listener: AudioOutputProvider.Listener) = Unit
        override fun removeListener(listener: AudioOutputProvider.Listener) = Unit
        override fun release() = Unit
    }

    private fun sink(rate: Int = RATE): DspAudioSink {
        val media3 = DefaultAudioSink.Builder(RuntimeEnvironment.getApplication())
            .setEnableFloatOutput(true).setAudioOutputProvider(provider).build()
        return DspAudioSink(media3, listOf(GainAudioProcessor()), routeSignature = { route }).apply {
            configure(
                Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setPcmEncoding(C.ENCODING_PCM_16BIT)
                    .setSampleRate(rate).setChannelCount(2).build(),
                0,
                null,
            )
            play()
        }
    }

    private var nextTimeUs = 0L
    /** The sink wants to see the same buffer again before anything else. */
    private var waiting = false
    private var current = buffer()

    private fun buffer(): ByteBuffer = ByteBuffer.allocateDirect(BUFFER_FRAMES * BYTES_PER_FRAME).order(ByteOrder.LITTLE_ENDIAN)

    /** One turn of the player's loop every 10 ms, the way the renderer feeds the sink. */
    private fun AudioSink.feed(turns: Int, until: () -> Boolean = { false }): Boolean {
        repeat(turns) {
            waiting = !handleBuffer(current, nextTimeUs, 1)
            if (!waiting) {
                nextTimeUs += BUFFER_FRAMES * 1_000_000L / RATE
                current = buffer()
            }
            dac.playFor(RATE / 100)
            phone.playFor(RATE / 100)
            ShadowSystemClock.advanceBy(Duration.ofMillis(10))
            if (until()) return true
        }
        return until()
    }

    @Test
    fun `music goes on over the phone when the DAC is pulled out`() {
        val sink = sink()
        sink.feed(100)
        assertTrue(dac.writtenFrames > 0)
        dac.release()
        route = PHONE
        assertTrue("the phone stays silent", sink.feed(300) { phone.writtenFrames > RATE / 2 })
    }

    @Test
    fun `also when the DAC had just taken everything`() {
        val sink = sink()
        dac.capacityFrames = Int.MAX_VALUE
        sink.feed(20)
        dac.release()
        route = PHONE
        assertTrue("the phone stays silent", sink.feed(300) { phone.writtenFrames > RATE / 2 })
    }

    @Test
    fun `also when the engine gives up on a DAC that is still there`() {
        val sink = sink()
        sink.feed(50)
        engineFails = true
        dac.stalled = true
        assertTrue(sink.feed(50) { dac.stalledSeen })
        route = PHONE
        assertTrue("the phone stays silent", sink.feed(300) { phone.writtenFrames > RATE / 2 })
    }

    @Test
    fun `play after a DAC was pulled out while paused is heard at once`() {
        val sink = sink()
        sink.feed(50)
        sink.pause()
        dac.gone = true
        route = PHONE
        ShadowSystemClock.advanceBy(Duration.ofMinutes(1))
        val pressedAt = SystemClock.elapsedRealtime()
        sink.play()
        assertTrue("the phone stays silent", sink.feed(300) { phone.writtenFrames > 0 })
        assertTrue(SystemClock.elapsedRealtime() - pressedAt < 200)
    }

    @Test
    fun `plugging a DAC in loses no music`() {
        route = PHONE
        val sink = sink()
        sink.feed(100)
        route = DAC
        assertTrue("the DAC stays silent", sink.feed(300) { dac.writtenFrames > RATE / 2 })
        val taken = nextTimeUs * RATE / 1_000_000
        assertTrue("${phone.writtenFrames} + ${dac.writtenFrames} of $taken", phone.writtenFrames + dac.writtenFrames >= taken - BUFFER_FRAMES)
    }

    @Test
    fun `a song the DAC engine converts to another rate comes to its end`() {
        dac.hardwareRateHz = RATE / 2
        val sink = sink()
        val before = nextTimeUs + 500_000
        assertTrue(sink.feed(200) { nextTimeUs > before && !waiting })
        repeat(200) {
            sink.playToEndOfStream()
            dac.playFor(RATE / 100)
            ShadowSystemClock.advanceBy(Duration.ofMillis(10))
        }
        assertEquals(dac.writtenFrames, dac.playedFrames)
        assertTrue(sink.isEnded())
        assertFalse(sink.hasPendingData())
    }

    @Test
    fun `native DSD starts over once when its DAC is gone`() {
        var prepared = 0
        val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, _ ->
            if (method.name == "prepare") prepared++
            null
        } as Player
        val recovery = RouteLossRecovery(player, { true }) { route }
        val failure = PlaybackException("", null, PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED)
        recovery.onIsPlayingChanged(true)
        recovery.onPlayerError(failure)
        assertEquals("the DAC is still there", 0, prepared)
        route = PHONE
        recovery.onPlayerError(PlaybackException("", null, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
        assertEquals("the output has nothing to do with it", 0, prepared)
        recovery.onPlayerError(failure)
        recovery.onPlayerError(failure)
        assertEquals(1, prepared)
    }

    @Test
    fun onlyPacketErrorsCloseTogetherGiveUpTheDac() {
        var failures = 0
        val output = UsbDirectAudioOutput(dac, false, false, null, CoroutineScope(Dispatchers.Unconfined)) { failures++; true }
        fun lose(packets: Long, every: Duration) {
            ShadowSystemClock.advanceBy(every)
            dac.packetErrors += packets
            dac.playedFrames = dac.writtenFrames
            output.write(ByteBuffer.allocateDirect(BYTES_PER_FRAME), 1, 0)
        }
        repeat(200) { lose(packets = 1, every = Duration.ofSeconds(1)) }
        assertEquals("a packet lost now and then", 0, failures)
        repeat(4) { lose(packets = 20, every = Duration.ofMillis(100)) }
        assertEquals(1, failures)
    }

    /** Takes sound until its buffer is full and plays it as the test's clock moves. */
    private class FakeStream : ExternalAudioStream {
        var capacityFrames = CAPACITY_FRAMES
        var writtenFrames = 0L
        var playedFrames = 0L
        var stalled = false
        var stalledSeen = false
        var packetErrors = 0L
        /** The DAC was handed back while paused and is not there any more. */
        var gone = false
        var hardwareRateHz = RATE
        private var released = false
        override val isReleased get() = released
        private var playing = false

        override val sampleRateHz get() = RATE
        override val outputSampleRateHz get() = hardwareRateHz
        override val channelCount = 2
        override val bytesPerFrame = BYTES_PER_FRAME
        override val bufferSizeInFrames get() = capacityFrames.toLong()

        fun playFor(frames: Int) {
            if (playing && !released && !stalled) playedFrames = minOf(writtenFrames, playedFrames + frames)
        }

        override fun play() {
            if (gone) throw ExternalAudioStreamException(ExternalAudioError.DeviceDetached)
            playing = true
        }

        override fun pause() { playing = false }

        override fun write(buffer: ByteBuffer): Int {
            if (released || gone) throw ExternalAudioStreamException(ExternalAudioError.DeviceDetached)
            val room = (capacityFrames - (writtenFrames - playedFrames)).coerceAtLeast(0)
            val frames = minOf(room, buffer.remaining().toLong() / bytesPerFrame).toInt()
            writtenFrames += frames
            buffer.position(buffer.position() + frames * bytesPerFrame)
            return frames * bytesPerFrame
        }

        override fun flush() = Unit
        override fun drain() = Unit
        override fun setVolume(volume: Float) = Unit
        override fun release() { released = true }
        override fun positionUs() = if (released) 0L else playedFrames * 1_000_000L / RATE
        override fun isStalled() = stalled.also { if (it) stalledSeen = true }
        override fun isDrained() = playedFrames == writtenFrames
        override fun stats() = UsbDirectStreamStats(packetErrorCount = packetErrors)
    }

    private companion object {
        const val DAC = 1L
        const val PHONE = 2L
        const val RATE = 48_000
        const val BYTES_PER_FRAME = 4
        const val BUFFER_FRAMES = 1_024
        const val CAPACITY_FRAMES = 12_000
    }
}

package com.tanos.inami.playback.external

import android.media.AudioDeviceInfo
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import com.tanos.inami.externalaudio.ExternalAudioStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.roundToLong

@UnstableApi
internal class UsbDirectAudioOutput(
    private val stream: ExternalAudioStream,
    private val inputEncoding: Int,
    private val decision: ExternalAudioRouteDecision.Direct,
) : AudioOutput {
    private val listeners = CopyOnWriteArraySet<AudioOutput.Listener>()
    private val transformBuffer = ByteBuffer.allocateDirect(TRANSFORM_BUFFER_BYTES)
        .order(ByteOrder.LITTLE_ENDIAN)
    private var pendingSource: ByteBuffer? = null
    private var pendingInputBytes = 0
    private var volume = 1f
    private var playing = false
    private var released = false
    private var positionAdvancingReported = false
    private var lastUnderrunCount = 0L

    override fun play() {
        if (released) return
        playing = true
        stream.play()
    }

    override fun pause() {
        if (released) return
        playing = false
        stream.pause()
    }

    override fun write(
        buffer: ByteBuffer,
        encodedAccessUnitCount: Int,
        presentationTimeUs: Long,
    ): Boolean {
        if (released) throw AudioOutput.WriteException(ERROR_RELEASED, false)
        try {
            val handled = if (needsTransform()) writeTransformed(buffer) else {
                stream.write(buffer)
                !buffer.hasRemaining()
            }
            reportRuntimeEvents()
            return handled
        } catch (error: Exception) {
            throw AudioOutput.WriteException(ERROR_NATIVE_WRITE, true)
        }
    }

    override fun flush() {
        pendingSource = null
        pendingInputBytes = 0
        transformBuffer.clear().limit(0)
        positionAdvancingReported = false
        lastUnderrunCount = 0
        if (!released) stream.flush()
    }

    override fun stop() {
        playing = false
        if (!released) stream.stop()
    }

    override fun release() {
        if (released) return
        released = true
        playing = false
        stream.release()
        listeners.forEach(AudioOutput.Listener::onReleased)
        listeners.clear()
    }

    override fun setVolume(volume: Float) {
        if (decision.softwareVolume && !decision.bitPerfectActive) {
            this.volume = volume.coerceIn(0f, 1f)
        }
    }

    override fun isOffloadedPlayback(): Boolean = false

    override fun getAudioSessionId(): Int = C.AUDIO_SESSION_ID_UNSET

    override fun getSampleRate(): Int = stream.sampleRateHz

    override fun getBufferSizeInFrames(): Long = stream.bufferSizeInFrames

    override fun getPositionUs(): Long = stream.positionUs()

    override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT

    override fun isStalled(): Boolean = stream.isStalled()

    override fun addListener(listener: AudioOutput.Listener) {
        listeners += listener
    }

    override fun removeListener(listener: AudioOutput.Listener) {
        listeners -= listener
    }

    override fun setPlaybackParameters(playbackParams: PlaybackParameters) = Unit

    override fun setOffloadDelayPadding(delayInFrames: Int, paddingInFrames: Int) = Unit

    override fun setOffloadEndOfStream() = Unit

    override fun attachAuxEffect(effectId: Int) = Unit

    override fun setAuxEffectSendLevel(level: Float) = Unit

    override fun setPreferredDevice(preferredDevice: AudioDeviceInfo?) = Unit

    private fun needsTransform(): Boolean =
        decision.repackPacked24To32 ||
            decision.supportWithTranscoding ||
            (decision.softwareVolume && volume != 1f)

    private fun writeTransformed(source: ByteBuffer): Boolean {
        while (true) {
            if (transformBuffer.hasRemaining()) {
                stream.write(transformBuffer)
                if (transformBuffer.hasRemaining()) return false
                val original = pendingSource
                if (original != null) original.position(original.position() + pendingInputBytes)
                pendingSource = null
                pendingInputBytes = 0
            }
            if (!source.hasRemaining()) return true
            if (pendingSource != null && pendingSource !== source) {
                throw IllegalStateException("Media3 changed USB source buffer before it was consumed")
            }
            fillTransformBuffer(source)
        }
    }

    private fun fillTransformBuffer(source: ByteBuffer) {
        val inputBytesPerSample = inputBytesPerSample(inputEncoding)
        val inputFrameBytes = inputBytesPerSample * stream.channelCount
        val outputFrameBytes = stream.bytesPerFrame
        val frameCount = minOf(
            source.remaining() / inputFrameBytes,
            transformBuffer.capacity() / outputFrameBytes,
        )
        if (frameCount <= 0) throw IllegalArgumentException("Incomplete PCM frame")

        transformBuffer.clear()
        val input = source.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        repeat(frameCount * stream.channelCount) {
            val sample = readSample(input, inputBytesPerSample)
            val scaled = if (decision.softwareVolume && !decision.bitPerfectActive) {
                (sample * volume).roundToLong()
            } else {
                sample
            }
            writeSample(transformBuffer, scaled, inputBytesPerSample)
        }
        transformBuffer.flip()
        pendingSource = source
        pendingInputBytes = frameCount * inputFrameBytes
    }

    private fun readSample(input: ByteBuffer, bytes: Int): Long = when (bytes) {
        2 -> input.short.toLong()
        3 -> {
            val value = (input.get().toInt() and 0xff) or
                ((input.get().toInt() and 0xff) shl 8) or
                ((input.get().toInt() and 0xff) shl 16)
            (value shl 8 shr 8).toLong()
        }
        4 -> input.int.toLong()
        else -> error("Unsupported PCM slot")
    }

    private fun writeSample(output: ByteBuffer, sample: Long, inputBytes: Int) {
        val outputBytes = decision.streamRequest.pcm.bytesPerSampleSlot
        val inputBits = inputBytes * 8
        val outputBits = decision.streamRequest.pcm.validBitsPerSample
        val shifted = when {
            inputBits > outputBits -> sample shr (inputBits - outputBits)
            inputBits < outputBits -> sample shl (outputBits - inputBits)
            else -> sample
        }
        val minimum = -(1L shl (outputBits - 1))
        val maximum = (1L shl (outputBits - 1)) - 1
        val clamped = shifted.coerceIn(minimum, maximum).toInt()
        when (outputBytes) {
            2 -> output.putShort(clamped.toShort())
            3 -> {
                output.put((clamped and 0xff).toByte())
                output.put((clamped ushr 8 and 0xff).toByte())
                output.put((clamped ushr 16 and 0xff).toByte())
            }
            4 -> output.putInt(clamped)
            else -> error("Unsupported USB PCM slot")
        }
    }

    private fun reportRuntimeEvents() {
        if (playing && !positionAdvancingReported) {
            positionAdvancingReported = true
            listeners.forEach { it.onPositionAdvancing(System.currentTimeMillis()) }
        }
        val underruns = stream.stats().underrunCount
        if (underruns > lastUnderrunCount) {
            lastUnderrunCount = underruns
            listeners.forEach(AudioOutput.Listener::onUnderrun)
        }
    }

    private fun inputBytesPerSample(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT -> 4
        else -> throw IllegalArgumentException("Unsupported PCM encoding: $encoding")
    }

    private companion object {
        const val TRANSFORM_BUFFER_BYTES = 64 * 1024
        const val ERROR_RELEASED = -20_001
        const val ERROR_NATIVE_WRITE = -20_002
    }
}

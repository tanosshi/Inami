package com.tanos.inami.playback.audio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.tanos.inami.externalaudio.Dsd
import com.tanos.inami.externalaudio.NativeSampleRateConverter
import com.tanos.inami.model.UsbResamplerQuality
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Decides whether a stream should be resampled to its output's mixer rate before Android mixes it. */
internal interface OutputRatePolicy {
    fun targetRateHz(format: Format): Int?
    val quality: UsbResamplerQuality
    fun onPathChanged(sourceRateHz: Int?, deliveredRateHz: Int?, channelCount: Int?)
}

/**
 * Runs Inami's sample-preserving DSP (ReplayGain, normalisation, equaliser) at the source bit depth,
 * ahead of [delegate]. DefaultAudioSink only applies its processor chain after narrowing to 16-bit
 * PCM, which truncates 24-bit audio; here the chain runs first so the delegate receives full
 * resolution PCM and, with float output enabled, carries it to the output untouched.
 *
 * For speakers and Bluetooth the stream can then be resampled with libsoxr to the rate the output's
 * mixer runs at, so Android's own resampler never touches it. Speed changes need the mixer path, so
 * resampling stands aside while one is active.
 *
 * Long silence is left out before all of that, see [SilenceSkipper]. [delegate] never hears about it and
 * keeps its own clock.
 */
@UnstableApi
internal class DspAudioSink(
    delegate: AudioSink,
    private val processors: List<AudioProcessor>,
    private val ratePolicy: OutputRatePolicy? = null,
    private val reporter: PipelineReporter? = null,
    private val routeSignature: (() -> Long)? = null,
) : ForwardingAudioSink(delegate) {
    private val levelMeter = PlayheadLevelMeter()
    private var processingEnabled = false
    private var processedEncoding = C.ENCODING_INVALID
    private var channelCount = 0
    private var sourceRateHz = 0
    private var pendingOutput: ByteBuffer? = null
    private var pendingInput: ByteBuffer? = null
    private var pendingTimeUs = 0L

    private var converter: NativeSampleRateConverter? = null
    private var floatInput: ByteBuffer = EMPTY
    private var floatOutput: ByteBuffer = EMPTY
    private var converterNeedsReset = false
    private var tail: ByteBuffer? = null
    private var tailDrained = false
    private var lastBufferEndUs = 0L

    private val silence = SilenceSkipper()
    private var listener: AudioSink.Listener? = null
    private var speedChanged = false
    private var configured: Configured? = null
    private var appliedRouteSignature = 0L

    private var streamOffsetUs = C.TIME_UNSET
    private var flushedSinceStreamChange = true
    private var streamBoundaryPending = false

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        configured = Configured(inputFormat, specifiedBufferSize, outputChannels?.copyOf())
        appliedRouteSignature = routeSignature?.invoke() ?: 0L
        processingEnabled = MimeTypes.AUDIO_RAW == inputFormat.sampleMimeType &&
            inputFormat.pcmEncoding in DSP_PCM_ENCODINGS &&
            inputFormat.codecs != Dsd.CODECS_DOP
        var delegateFormat = inputFormat
        if (processingEnabled) {
            var format = AudioProcessor.AudioFormat(inputFormat)
            try {
                for (processor in processors) format = processor.configure(format)
            } catch (error: AudioProcessor.UnhandledAudioFormatException) {
                throw AudioSink.ConfigurationException(error, inputFormat)
            }
            processors.forEach(AudioProcessor::flush)
            processedEncoding = format.encoding
            channelCount = format.channelCount
            sourceRateHz = format.sampleRate
            silence.configure(inputFormat.pcmEncoding, inputFormat.channelCount, inputFormat.sampleRate)
            delegateFormat = configureResampler(inputFormat) ?: inputFormat
        } else {
            silence.endOfStream()
            releaseConverter()
        }
        clearPending()
        levelMeter.clear()
        if (MimeTypes.AUDIO_RAW == inputFormat.sampleMimeType) {
            reporter?.onDecodedFormat(if (inputFormat.codecs == Dsd.CODECS_DOP) DOP_ENCODING_MARKER else inputFormat.pcmEncoding)
        }
        reporter?.onDsp()
        ratePolicy?.onPathChanged(
            sourceRateHz = inputFormat.sampleRate.takeIf { it > 0 },
            deliveredRateHz = delegateFormat.sampleRate.takeIf { it > 0 },
            channelCount = inputFormat.channelCount.takeIf { it > 0 },
        )
        super.configure(delegateFormat, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        // Never halfway through a buffer: the delegate insists on getting that one again.
        if (pendingOutput == null && rerouteIfNeeded()) return false
        if (!processingEnabled) {
            return super.handleBuffer(buffer, silence.sinkTimeUs(presentationTimeUs), encodedAccessUnitCount)
        }
        if (pendingOutput == null || pendingInput !== buffer) {
            if (streamBoundaryPending) {
                streamBoundaryPending = false
                processors.forEach { (it as? StreamBoundaryListener)?.onStreamBoundary() }
            }
            flushedSinceStreamChange = false
            val audible = silence.process(buffer, presentationTimeUs)
            if (audible !== buffer) buffer.position(buffer.limit())
            if (!audible.hasRemaining()) return true
            pendingInput = buffer
            pendingTimeUs = silence.outputTimeUs
            tailDrained = false
            val processed = process(audible)
            if (reporter?.levelsObserved == true) {
                levelMeter.analyze(processed, processedEncoding, channelCount, sourceRateHz, pendingTimeUs)
            }
            val frames = processed.remaining() / (pcmBytesPerSample(processedEncoding) * channelCount)
            lastBufferEndUs = pendingTimeUs + frames * C.MICROS_PER_SECOND / sourceRateHz
            pendingOutput = converter?.let { resample(it, processed, frames) } ?: processed
        }
        val output = pendingOutput ?: return true
        val handled = super.handleBuffer(output, pendingTimeUs, encodedAccessUnitCount)
        if (handled) clearPending()
        publishLevels()
        return handled
    }

    override fun playToEndOfStream() {
        silence.endOfStream()
        val active = converter
        if (active != null && !tailDrained) {
            if (tail == null) {
                val capacity = floatOutput.capacity() / (channelCount * FLOAT_BYTES)
                floatOutput.clear()
                val produced = if (capacity > 0) active.drain(floatOutput, capacity) else 0
                converterNeedsReset = true
                if (produced == 0) {
                    tailDrained = true
                } else {
                    tail = floatOutput.duplicate().order(ByteOrder.nativeOrder()).apply {
                        position(0)
                        limit(produced * channelCount * FLOAT_BYTES)
                    }
                }
            }
            tail?.let { remaining ->
                if (!super.handleBuffer(remaining, lastBufferEndUs, 1)) return
                tail = null
                tailDrained = true
            }
        }
        super.playToEndOfStream()
    }

    override fun hasPendingData(): Boolean = pendingOutput != null || tail != null || super.hasPendingData()

    override fun isEnded(): Boolean {
        if (pendingOutput != null || tail != null || !super.isEnded()) return false
        // Once the sound has ended the player counts on by itself, so silence left out at the end has to show first.
        return !silence.applyPendingJump()
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val sinkPositionUs = super.getCurrentPositionUs(sourceEnded)
        if (sinkPositionUs == AudioSink.CURRENT_POSITION_NOT_SET) return sinkPositionUs
        val positionUs = silence.mediaPositionUs(sinkPositionUs)
        if (silence.takeJump()) listener?.onSilenceSkipped()
        return positionUs
    }

    override fun setListener(listener: AudioSink.Listener) {
        this.listener = listener
        super.setListener(SinkListener(listener))
    }

    /** The delegate's own silence processor stays off: it only handles 16-bit sound and cuts musical pauses. */
    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {
        silence.enabled = skipSilenceEnabled
        listener?.onSkipSilenceEnabledChanged(skipSilenceEnabled)
    }

    override fun getSkipSilenceEnabled(): Boolean = silence.enabled

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        speedChanged = playbackParameters.speed != 1f || playbackParameters.pitch != 1f
        super.setPlaybackParameters(playbackParameters)
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        if (outputStreamOffsetUs != streamOffsetUs) {
            if (!flushedSinceStreamChange && streamOffsetUs != C.TIME_UNSET) streamBoundaryPending = true
            streamOffsetUs = outputStreamOffsetUs
        }
        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
    }

    override fun flush() {
        flushedSinceStreamChange = true
        streamBoundaryPending = false
        clearPending()
        levelMeter.clear()
        silence.flush()
        if (processingEnabled) processors.forEach(AudioProcessor::flush)
        converter?.reset()
        converterNeedsReset = false
        super.flush()
    }

    override fun reset() {
        flushedSinceStreamChange = true
        streamBoundaryPending = false
        streamOffsetUs = C.TIME_UNSET
        clearPending()
        silence.flush()
        processingEnabled = false
        processors.forEach(AudioProcessor::reset)
        releaseConverter()
        super.reset()
    }

    override fun release() {
        releaseConverter()
        super.release()
    }

    private fun configureResampler(inputFormat: Format): Format? {
        val policy = ratePolicy
        val target = policy
            ?.takeUnless { speedChanged }
            ?.targetRateHz(inputFormat)
            ?.takeIf { it > 0 && it != sourceRateHz }
        if (policy == null || target == null) {
            releaseConverter()
            return null
        }
        val current = converter
        if (current == null || current.inputRateHz != sourceRateHz || current.outputRateHz != target ||
            current.channelCount != channelCount
        ) {
            releaseConverter()
            converter = NativeSampleRateConverter.create(sourceRateHz, target, channelCount, policy.quality)
                ?: return null
        }
        val ratio = target.toDouble() / sourceRateHz
        return inputFormat.buildUpon()
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .setSampleRate(target)
            .setEncoderDelay((inputFormat.encoderDelay * ratio).roundToInt())
            .setEncoderPadding((inputFormat.encoderPadding * ratio).roundToInt())
            .build()
    }

    private fun process(input: ByteBuffer): ByteBuffer {
        var current = input
        for (processor in processors) {
            processor.queueInput(current)
            current = processor.getOutput()
        }
        input.position(input.limit())
        return current
    }

    private fun resample(active: NativeSampleRateConverter, processed: ByteBuffer, frames: Int): ByteBuffer {
        if (converterNeedsReset) {
            active.reset()
            converterNeedsReset = false
        }
        val samples = frames * channelCount
        floatInput = ensureCapacity(floatInput, samples * FLOAT_BYTES)
        floatInput.clear()
        processed.order(ByteOrder.LITTLE_ENDIAN)
        if (processedEncoding == C.ENCODING_PCM_FLOAT) {
            floatInput.put(processed)
        } else {
            repeat(samples) { floatInput.putFloat(processed.readNormalizedSample(processedEncoding)) }
        }
        val ratio = active.outputRateHz.toDouble() / active.inputRateHz
        val capacityFrames = ceil(frames * ratio).toInt() + RESAMPLER_SLACK_FRAMES
        floatOutput = ensureCapacity(floatOutput, capacityFrames * channelCount * FLOAT_BYTES)
        floatOutput.clear()

        var consumed = 0
        var produced = 0
        while (consumed < frames) {
            val input = floatInput.duplicate().order(ByteOrder.nativeOrder())
                .position(consumed * channelCount * FLOAT_BYTES) as ByteBuffer
            val output = floatOutput.duplicate().order(ByteOrder.nativeOrder())
                .position(produced * channelCount * FLOAT_BYTES) as ByteBuffer
            val result = active.process(input.slice(), frames - consumed, output.slice(), capacityFrames - produced)
            consumed += result.consumedFrames
            produced += result.producedFrames
            if (result.consumedFrames == 0) break
        }
        return floatOutput.duplicate().order(ByteOrder.nativeOrder()).apply {
            position(0)
            limit(produced * channelCount * FLOAT_BYTES)
        }
    }

    private fun ensureCapacity(buffer: ByteBuffer, bytes: Int): ByteBuffer =
        if (buffer.capacity() >= bytes) {
            buffer
        } else {
            ByteBuffer.allocateDirect(bytes.coerceAtLeast(buffer.capacity() * 2)).order(ByteOrder.nativeOrder())
        }

    private fun releaseConverter() {
        converter?.close()
        converter = null
        converterNeedsReset = false
        tail = null
        tailDrained = false
    }

    private fun publishLevels() {
        val activeReporter = reporter ?: return
        if (!activeReporter.levelsObserved) {
            levelMeter.clear()
            return
        }
        val position = super.getCurrentPositionUs(false)
        if (position != AudioSink.CURRENT_POSITION_NOT_SET) levelMeter.publishUpTo(position, activeReporter)
    }

    private fun clearPending() {
        pendingOutput = null
        pendingInput = null
    }

    private fun rerouteIfNeeded(): Boolean {
        val signature = routeSignature ?: return false
        val current = configured ?: return false
        val target = signature()
        if (target == appliedRouteSignature) return false
        appliedRouteSignature = target
        return try {
            configure(current.format, current.bufferSize, current.channels)
            true
        } catch (error: AudioSink.ConfigurationException) {
            false
        }
    }

    /**
     * Passes everything on except the delegate's silence setting, which is always off and would make the player forget
     * its own. Written out because Kotlin's delegation leaves out the default methods of a Java interface.
     */
    private class SinkListener(private val target: AudioSink.Listener) : AudioSink.Listener {
        override fun onPositionDiscontinuity() = target.onPositionDiscontinuity()

        override fun onPositionAdvancing(playoutStartSystemTimeMs: Long) = target.onPositionAdvancing(playoutStartSystemTimeMs)

        override fun onUnderrun(bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) =
            target.onUnderrun(bufferSize, bufferSizeMs, elapsedSinceLastFeedMs)

        override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) = Unit

        override fun onOffloadBufferEmptying() = target.onOffloadBufferEmptying()

        override fun onOffloadBufferFull() = target.onOffloadBufferFull()

        override fun onAudioSinkError(audioSinkError: Exception) = target.onAudioSinkError(audioSinkError)

        override fun onAudioCapabilitiesChanged() = target.onAudioCapabilitiesChanged()

        override fun onAudioTrackInitialized(audioTrackConfig: AudioSink.AudioTrackConfig) =
            target.onAudioTrackInitialized(audioTrackConfig)

        override fun onAudioTrackReleased(audioTrackConfig: AudioSink.AudioTrackConfig) =
            target.onAudioTrackReleased(audioTrackConfig)
    }

    private class Configured(
        val format: Format,
        val bufferSize: Int,
        val channels: IntArray?,
    )

    companion object {
        const val DOP_ENCODING_MARKER = -0x0D0D
        private const val FLOAT_BYTES = 4
        private const val RESAMPLER_SLACK_FRAMES = 512
        private val EMPTY: ByteBuffer = ByteBuffer.allocateDirect(0)
    }
}

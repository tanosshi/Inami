package com.tanos.inami.playback.audio.equalizer

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.playback.audio.DSP_PCM_ENCODINGS
import com.tanos.inami.playback.audio.PcmSampleQuantizer
import com.tanos.inami.playback.audio.pcmBytesPerSample
import com.tanos.inami.playback.audio.readNormalizedSample
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val INITIAL_SAMPLE_CAPACITY = 2_048

@UnstableApi
class ParametricEqualizerAudioProcessor(
    private val runtime: EqualizerRuntime,
    private val analyzer: EqualizerAnalyzer,
    private val captureAnalyzer: () -> Boolean = { true },
) : BaseAudioProcessor() {
    private val engine = EqualizerDspEngine()
    private var reusableSamples = FloatArray(0)
    private var reusableInputSamples = FloatArray(0)
    private val quantizer = PcmSampleQuantizer()
    private var configuredEncoding = C.ENCODING_INVALID
    private var configuredChannels = 0
    private var configuredSampleRate = 0

    val meters: EqualizerMeterSnapshot
        get() = engine.meterSnapshot()

    val isTransparent: Boolean
        get() = !runtime.latest().enabled && !engine.isTransitioning

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        requireSupportedEncoding(inputAudioFormat)
        configuredEncoding = inputAudioFormat.encoding
        configuredChannels = inputAudioFormat.channelCount
        configuredSampleRate = inputAudioFormat.sampleRate
        quantizer.configure(configuredChannels)
        runtime.configure(inputAudioFormat.sampleRate)
        engine.configure(inputAudioFormat.sampleRate, configuredChannels)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytesPerSample = pcmBytesPerSample(configuredEncoding)
        val bytesPerFrame = bytesPerSample * configuredChannels
        val frameCount = inputBuffer.remaining() / bytesPerFrame
        if (frameCount <= 0) return
        val inputStartPosition = inputBuffer.position()
        val snapshot = runtime.latest()
        engine.submit(snapshot)
        val captureAnalysis = captureAnalyzer() && analyzer.shouldCapture
        val exactDryPassThrough = !snapshot.enabled && !engine.isTransitioning
        if (exactDryPassThrough && !captureAnalysis) {
            val output = replaceOutputBuffer(inputBuffer.remaining())
            output.put(inputBuffer)
            output.flip()
            return
        }
        val sampleCount = frameCount * configuredChannels
        ensureSampleCapacity(sampleCount, captureAnalysis)
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        var index = 0
        while (index < sampleCount) {
            reusableSamples[index] = inputBuffer.readNormalizedSample(configuredEncoding)
            index++
        }
        if (captureAnalysis) {
            reusableSamples.copyInto(reusableInputSamples, endIndex = sampleCount)
        }
        engine.processInterleaved(reusableSamples, frameCount)
        val comparisonGain = if (captureAnalysis) {
            analyzer.capture(
                input = reusableInputSamples,
                output = reusableSamples,
                frameCount = frameCount,
                channelCount = configuredChannels,
                sampleRate = configuredSampleRate,
                equalized = snapshot.enabled,
                meters = engine.meterSnapshot(),
            )
        } else {
            1f
        }
        val outputSize = frameCount * bytesPerFrame
        if (exactDryPassThrough) {
            val originalLimit = inputBuffer.limit()
            inputBuffer.position(inputStartPosition)
            inputBuffer.limit(inputStartPosition + outputSize)
            val output = replaceOutputBuffer(outputSize)
            output.put(inputBuffer)
            output.flip()
            inputBuffer.limit(originalLimit)
            return
        }
        val output = replaceOutputBuffer(outputSize).order(ByteOrder.LITTLE_ENDIAN)
        var outputIndex = 0
        var channel = 0
        while (outputIndex < sampleCount) {
            quantizer.write(
                output = output,
                value = reusableSamples[outputIndex] * comparisonGain,
                encoding = configuredEncoding,
                channel = channel,
            )
            outputIndex++
            channel++
            if (channel == configuredChannels) channel = 0
        }
        output.flip()
    }

    override fun onFlush() {
        engine.flush()
        if (captureAnalyzer()) analyzer.flush()
    }

    override fun onReset() {
        configuredEncoding = C.ENCODING_INVALID
        configuredChannels = 0
        configuredSampleRate = 0
        reusableSamples = FloatArray(0)
        reusableInputSamples = FloatArray(0)
        if (captureAnalyzer()) analyzer.flush()
        engine.reset()
    }

    private fun ensureSampleCapacity(required: Int, captureInput: Boolean) {
        if (reusableSamples.size < required) {
            reusableSamples = FloatArray(nextBufferCapacity(reusableSamples.size, required))
        }
        if (captureInput && reusableInputSamples.size < required) {
            reusableInputSamples = FloatArray(nextBufferCapacity(reusableInputSamples.size, required))
        }
    }

    private fun nextBufferCapacity(current: Int, required: Int): Int {
        var capacity = current.coerceAtLeast(INITIAL_SAMPLE_CAPACITY)
        while (capacity < required) capacity = capacity shl 1
        return capacity
    }

    private fun requireSupportedEncoding(format: AudioFormat) {
        if (
            format.channelCount !in 1..8 ||
            format.encoding !in DSP_PCM_ENCODINGS
        ) {
            throw AudioProcessor.UnhandledAudioFormatException(format)
        }
    }
}

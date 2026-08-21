package com.tanos.inami.playback.audio.equalizer

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

private const val INITIAL_SAMPLE_CAPACITY = 2_048

@UnstableApi
class ParametricEqualizerAudioProcessor(
    private val runtime: EqualizerRuntime,
    private val analyzer: EqualizerAnalyzer,
    private val captureAnalyzer: Boolean = true,
) : BaseAudioProcessor() {
    private val engine = EqualizerDspEngine()
    private var reusableSamples = FloatArray(0)
    private var reusableInputSamples = FloatArray(0)
    private var ditherStates = IntArray(0)
    private var configuredEncoding = C.ENCODING_INVALID
    private var configuredChannels = 0
    private var configuredSampleRate = 0

    val meters: EqualizerMeterSnapshot
        get() = engine.meterSnapshot()

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        requireSupportedEncoding(inputAudioFormat)
        configuredEncoding = inputAudioFormat.encoding
        configuredChannels = inputAudioFormat.channelCount
        configuredSampleRate = inputAudioFormat.sampleRate
        ditherStates = IntArray(configuredChannels) { channel -> 0x6D2B79F5 xor (channel * 0x9E3779B9.toInt()) }
        runtime.configure(inputAudioFormat.sampleRate)
        engine.configure(inputAudioFormat.sampleRate, configuredChannels)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytesPerSample = bytesPerSample(configuredEncoding)
        val bytesPerFrame = bytesPerSample * configuredChannels
        val frameCount = inputBuffer.remaining() / bytesPerFrame
        if (frameCount <= 0) return
        val inputStartPosition = inputBuffer.position()
        val snapshot = runtime.latest()
        engine.submit(snapshot)
        val captureAnalysis = captureAnalyzer && analyzer.shouldCapture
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
            reusableSamples[index] = decode(inputBuffer, configuredEncoding)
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
            encode(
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
        if (captureAnalyzer) analyzer.flush()
    }

    override fun onReset() {
        configuredEncoding = C.ENCODING_INVALID
        configuredChannels = 0
        configuredSampleRate = 0
        reusableSamples = FloatArray(0)
        reusableInputSamples = FloatArray(0)
        ditherStates = IntArray(0)
        if (captureAnalyzer) analyzer.flush()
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
            format.encoding !in setOf(
                C.ENCODING_PCM_16BIT,
                C.ENCODING_PCM_24BIT,
                C.ENCODING_PCM_32BIT,
                C.ENCODING_PCM_FLOAT,
            )
        ) {
            throw AudioProcessor.UnhandledAudioFormatException(format)
        }
    }

    private fun decode(input: ByteBuffer, encoding: Int): Float = when (encoding) {
        C.ENCODING_PCM_16BIT -> input.short / 32_768f
        C.ENCODING_PCM_24BIT -> {
            val packed = input.get().toInt() and 0xFF or
                ((input.get().toInt() and 0xFF) shl 8) or
                ((input.get().toInt()) shl 16)
            packed / 8_388_608f
        }
        C.ENCODING_PCM_32BIT -> (input.int / 2_147_483_648.0).toFloat()
        C.ENCODING_PCM_FLOAT -> input.float.takeIf(Float::isFinite) ?: 0f
        else -> 0f
    }

    private fun encode(output: ByteBuffer, value: Float, encoding: Int, channel: Int) {
        val finite = value.takeIf(Float::isFinite) ?: 0f
        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                val quantized = quantize(finite, 32_768.0, channel)
                    .coerceIn(Short.MIN_VALUE.toLong(), Short.MAX_VALUE.toLong())
                output.putShort(quantized.toShort())
            }
            C.ENCODING_PCM_24BIT -> {
                val quantized = quantize(finite, 8_388_608.0, channel)
                    .coerceIn(-8_388_608L, 8_388_607L)
                    .toInt()
                output.put((quantized and 0xFF).toByte())
                output.put((quantized shr 8 and 0xFF).toByte())
                output.put((quantized shr 16 and 0xFF).toByte())
            }
            C.ENCODING_PCM_32BIT -> {
                val quantized = quantize(finite, 2_147_483_648.0, channel)
                    .coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
                output.putInt(quantized.toInt())
            }
            C.ENCODING_PCM_FLOAT -> output.putFloat(finite.coerceIn(-1f, 1f))
        }
    }

    private fun quantize(value: Float, scale: Double, channel: Int): Long {
        val clamped = value.toDouble().coerceIn(-1.0, 1.0 - 1.0 / scale)
        return kotlin.math.round(clamped * scale + triangularDither(channel)).toLong()
    }

    private fun triangularDither(channel: Int): Double =
        uniform(channel) - 0.5 + uniform(channel) - 0.5

    private fun uniform(channel: Int): Double {
        var state = ditherStates[channel]
        state = state xor (state shl 13)
        state = state xor (state ushr 17)
        state = state xor (state shl 5)
        ditherStates[channel] = state
        return (state.toLong() and 0xFFFF_FFFFL) / 4_294_967_296.0
    }

    private fun bytesPerSample(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
        else -> error("Unsupported PCM encoding: $encoding")
    }
}

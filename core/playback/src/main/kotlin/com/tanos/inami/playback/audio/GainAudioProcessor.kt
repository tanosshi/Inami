package com.tanos.inami.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min
import kotlin.math.pow

@UnstableApi
class GainAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var gainFactor: Float = 1f

    private val quantizer = PcmSampleQuantizer()
    private var encoding = C.ENCODING_INVALID
    private var channelCount = 0

    val currentFactor: Float get() = gainFactor

    /** True while the processor leaves samples bit-for-bit untouched. */
    val isTransparent: Boolean get() = gainFactor == 1f

    fun setGain(dbGain: Float?, peak: Float?, preAmpDb: Float = 0f) {
        if (dbGain == null) {
            gainFactor = if (preAmpDb == 0f) 1f else dbToFactor(preAmpDb)
            return
        }
        var factor = dbToFactor(dbGain + preAmpDb)
        if (peak != null && peak > 0f) {
            factor = min(factor, 1f / peak) // clipping guard
        }
        gainFactor = factor
    }

    override fun onReset() {
        gainFactor = 1f
        encoding = C.ENCODING_INVALID
        channelCount = 0
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding !in DSP_PCM_ENCODINGS) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        encoding = inputAudioFormat.encoding
        channelCount = inputAudioFormat.channelCount
        quantizer.configure(channelCount)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val factor = gainFactor
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size).order(ByteOrder.LITTLE_ENDIAN)
        if (factor == 1f) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val sampleCount = size / pcmBytesPerSample(encoding)
        var channel = 0
        repeat(sampleCount) {
            quantizer.write(out, inputBuffer.readNormalizedSample(encoding) * factor, encoding, channel)
            if (++channel == channelCount) channel = 0
        }
        inputBuffer.position(inputBuffer.limit())
        out.flip()
    }

    private companion object {
        fun dbToFactor(db: Float): Float = 10.0.pow(db / 20.0).toFloat()
    }
}

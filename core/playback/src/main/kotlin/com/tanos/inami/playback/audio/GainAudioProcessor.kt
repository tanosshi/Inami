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

    val currentFactor: Float get() = gainFactor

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
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) {
            inputAudioFormat
        } else {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val factor = gainFactor
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size).order(ByteOrder.nativeOrder())
        if (factor == 1f) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        val inShorts = inputBuffer.order(ByteOrder.nativeOrder()).asShortBuffer()
        while (inShorts.hasRemaining()) {
            val scaled = (inShorts.get() * factor)
                .coerceIn(Short.MIN_VALUE.toFloat(), Short.MAX_VALUE.toFloat())
            out.putShort(scaled.toInt().toShort())
        }
        inputBuffer.position(inputBuffer.limit())
        out.flip()
    }

    private companion object {
        fun dbToFactor(db: Float): Float = 10.0.pow(db / 20.0).toFloat()
    }
}

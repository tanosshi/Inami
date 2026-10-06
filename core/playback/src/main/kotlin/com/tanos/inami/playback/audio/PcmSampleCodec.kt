package com.tanos.inami.playback.audio

import androidx.media3.common.C
import java.nio.ByteBuffer
import kotlin.math.round

/** Linear PCM encodings the DSP chain processes without first narrowing to 16 bits. */
internal val DSP_PCM_ENCODINGS = setOf(
    C.ENCODING_PCM_16BIT,
    C.ENCODING_PCM_24BIT,
    C.ENCODING_PCM_32BIT,
    C.ENCODING_PCM_FLOAT,
)

internal fun pcmBytesPerSample(encoding: Int): Int = when (encoding) {
    C.ENCODING_PCM_16BIT -> 2
    C.ENCODING_PCM_24BIT -> 3
    C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
    else -> error("Unsupported PCM encoding: $encoding")
}

/** Reads one little-endian sample normalised so that full scale maps to [-1, 1). */
internal fun ByteBuffer.readNormalizedSample(encoding: Int): Float = when (encoding) {
    C.ENCODING_PCM_16BIT -> short / 32_768f
    C.ENCODING_PCM_24BIT -> {
        val packed = (get().toInt() and 0xFF) or
            ((get().toInt() and 0xFF) shl 8) or
            (get().toInt() shl 16)
        packed / 8_388_608f
    }
    C.ENCODING_PCM_32BIT -> (int / 2_147_483_648.0).toFloat()
    C.ENCODING_PCM_FLOAT -> float.takeIf(Float::isFinite) ?: 0f
    else -> 0f
}

/**
 * Requantises processed samples with TPDF dither so gain changes never leave truncation
 * distortion behind. Float output is written untouched apart from clipping protection.
 */
internal class PcmSampleQuantizer {
    private var states = IntArray(0)

    fun configure(channelCount: Int) {
        states = IntArray(channelCount.coerceAtLeast(1)) { channel ->
            0x6D2B79F5 xor (channel * 0x9E3779B9.toInt())
        }
    }

    fun write(output: ByteBuffer, value: Float, encoding: Int, channel: Int) {
        val finite = value.takeIf(Float::isFinite) ?: 0f
        when (encoding) {
            C.ENCODING_PCM_16BIT -> output.putShort(
                quantize(finite, 32_768.0, channel)
                    .coerceIn(Short.MIN_VALUE.toLong(), Short.MAX_VALUE.toLong())
                    .toInt()
                    .toShort(),
            )
            C.ENCODING_PCM_24BIT -> {
                val quantized = quantize(finite, 8_388_608.0, channel)
                    .coerceIn(-8_388_608L, 8_388_607L)
                    .toInt()
                output.put((quantized and 0xFF).toByte())
                output.put((quantized shr 8 and 0xFF).toByte())
                output.put((quantized shr 16 and 0xFF).toByte())
            }
            C.ENCODING_PCM_32BIT -> output.putInt(
                quantize(finite, 2_147_483_648.0, channel)
                    .coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
                    .toInt(),
            )
            C.ENCODING_PCM_FLOAT -> output.putFloat(finite.coerceIn(-1f, 1f))
        }
    }

    private fun quantize(value: Float, scale: Double, channel: Int): Long {
        val clamped = value.toDouble().coerceIn(-1.0, 1.0 - 1.0 / scale)
        return round(clamped * scale + uniform(channel) - 0.5 + uniform(channel) - 0.5).toLong()
    }

    private fun uniform(channel: Int): Double {
        if (states.isEmpty()) configure(1)
        val index = if (channel < states.size) channel else 0
        var state = states[index]
        state = state xor (state shl 13)
        state = state xor (state ushr 17)
        state = state xor (state shl 5)
        states[index] = state
        return (state.toLong() and 0xFFFF_FFFFL) / 4_294_967_296.0
    }
}

package com.tanos.inami.externalaudio

import com.tanos.inami.model.UsbResamplerQuality
import java.nio.ByteBuffer

/**
 * libsoxr float resampler with a 0 dBFS peak limiter, used ahead of Android's mixer so speakers and
 * Bluetooth receive audio already at the output's own rate. Buffers are direct, interleaved float.
 */
class NativeSampleRateConverter private constructor(
    private var handle: Long,
    val inputRateHz: Int,
    val outputRateHz: Int,
    val channelCount: Int,
) : AutoCloseable {

    data class Result(val consumedFrames: Int, val producedFrames: Int)

    fun process(input: ByteBuffer, inputFrames: Int, output: ByteBuffer, outputCapacityFrames: Int): Result {
        check(handle != 0L) { "Converter released" }
        val packed = nativeProcess(handle, input, inputFrames, output, outputCapacityFrames)
        if (packed < 0) throw IllegalStateException("libsoxr processing failed")
        return Result((packed ushr 32).toInt(), (packed and 0xFFFF_FFFFL).toInt())
    }

    fun drain(output: ByteBuffer, outputCapacityFrames: Int): Int =
        if (handle == 0L) 0 else nativeDrain(handle, output, outputCapacityFrames)

    fun reset() {
        if (handle != 0L) nativeReset(handle)
    }

    override fun close() {
        if (handle != 0L) {
            nativeRelease(handle)
            handle = 0L
        }
    }

    private external fun nativeProcess(
        handle: Long,
        input: ByteBuffer,
        inputFrames: Int,
        output: ByteBuffer,
        outputCapacityFrames: Int,
    ): Long

    private external fun nativeDrain(handle: Long, output: ByteBuffer, outputCapacityFrames: Int): Int
    private external fun nativeReset(handle: Long)
    private external fun nativeRelease(handle: Long)

    companion object {
        /** Returns null when the native library is missing or soxr rejects the configuration. */
        fun create(
            inputRateHz: Int,
            outputRateHz: Int,
            channelCount: Int,
            quality: UsbResamplerQuality,
        ): NativeSampleRateConverter? {
            if (!UsbAudioNativeBridge.available) return null
            val handle = UsbAudioNativeBridge.nativeCreateConverter(
                inputRateHz,
                outputRateHz,
                channelCount,
                if (quality == UsbResamplerQuality.HIGH) 0 else 1,
            )
            return if (handle == 0L) null else NativeSampleRateConverter(handle, inputRateHz, outputRateHz, channelCount)
        }
    }
}

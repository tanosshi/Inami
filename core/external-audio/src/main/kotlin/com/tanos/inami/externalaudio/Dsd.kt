package com.tanos.inami.externalaudio

import com.tanos.inami.model.DsdPcmRate
import java.nio.ByteBuffer
import java.nio.ByteOrder

object Dsd {
    const val MIME_TYPE = "audio/x-inami-dsd"

    /** Marks PCM that carries DoP and must reach the DAC unaltered. */
    const val CODECS_DOP = "dop"
    const val CODECS_DSF = "dsf"
    const val CODECS_DFF = "dff"

    val nativeAvailable: Boolean get() = UsbAudioNativeBridge.available

    const val DSD64_RATE_HZ = 2_822_400
    const val DSD128_RATE_HZ = 5_644_800
    const val DSD256_RATE_HZ = 11_289_600

    const val DOP_MARKER_A: Int = 0x05
    const val DOP_MARKER_B: Int = 0xFA

    fun multiple(dsdRateHz: Int): Int = when {
        dsdRateHz % 44_100 == 0 -> dsdRateHz / 44_100
        dsdRateHz % 48_000 == 0 -> dsdRateHz / 48_000
        else -> 0
    }

    fun label(dsdRateHz: Int): String {
        val multiple = multiple(dsdRateHz)
        if (multiple == 0) return "DSD"
        return if (dsdRateHz % 44_100 == 0) "DSD$multiple" else "DSD$multiple (48 kHz family)"
    }

    fun megahertz(dsdRateHz: Int): String = "%.4f MHz".format(dsdRateHz / 1_000_000.0)

    /** DoP carries 16 DSD bits per channel in each 24-bit PCM frame. */
    fun dopRateHz(dsdRateHz: Int): Int = dsdRateHz / 16

    fun pcmRateHz(dsdRateHz: Int, preference: DsdPcmRate): Int {
        val family44 = dsdRateHz % 44_100 == 0
        val wanted = if (family44) preference.rateHz else preference.rateHz / 44_100 * 48_000
        var rate = wanted
        while (rate > 0 && (dsdRateHz % rate != 0 || (dsdRateHz / rate) % 8 != 0)) rate /= 2
        return rate.coerceAtLeast(1)
    }
}

class NativeDsdConverter private constructor(
    private var handle: Long,
    val dsdRateHz: Int,
    val pcmRateHz: Int,
    val channelCount: Int,
) : AutoCloseable {
    private val bytesPerOutput = dsdRateHz / pcmRateHz / 8

    val taps: Int get() = if (handle == 0L) 0 else UsbAudioNativeBridge.nativeDsdTaps(handle)

    fun outputCapacity(byteFrames: Int): Int = byteFrames / bytesPerOutput + 1

    fun convert(input: ByteBuffer, inputOffset: Int, byteFrames: Int, output: ByteBuffer): Int {
        check(handle != 0L) { "Converter released" }
        val produced = UsbAudioNativeBridge.nativeDsdProcess(
            handle,
            input,
            inputOffset,
            byteFrames,
            output,
            output.capacity() / (channelCount * FLOAT_BYTES),
        )
        check(produced >= 0) { "DSD conversion failed" }
        return produced
    }

    fun reset() {
        if (handle != 0L) UsbAudioNativeBridge.nativeDsdReset(handle)
    }

    override fun close() {
        if (handle != 0L) {
            UsbAudioNativeBridge.nativeDsdRelease(handle)
            handle = 0L
        }
    }

    companion object {
        private const val FLOAT_BYTES = 4

        fun create(dsdRateHz: Int, channelCount: Int, pcmRateHz: Int, boost: Boolean): NativeDsdConverter? {
            if (!UsbAudioNativeBridge.available) return null
            val handle = UsbAudioNativeBridge.nativeCreateDsdConverter(
                dsdRateHz,
                channelCount,
                pcmRateHz,
                if (boost) 2f else 1f,
                boost,
            )
            return if (handle == 0L) null else NativeDsdConverter(handle, dsdRateHz, pcmRateHz, channelCount)
        }

        fun allocateOutput(frames: Int, channels: Int): ByteBuffer =
            ByteBuffer.allocateDirect(frames * channels * FLOAT_BYTES).order(ByteOrder.nativeOrder())
    }
}

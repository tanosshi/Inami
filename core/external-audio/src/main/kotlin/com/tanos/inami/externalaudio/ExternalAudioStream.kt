package com.tanos.inami.externalaudio

import com.tanos.inami.model.UsbBufferProfile
import com.tanos.inami.model.UsbResamplerQuality
import java.nio.ByteBuffer

/** PCM layouts Media3 hands to the USB output. [nativeId] is shared with the JNI engine. */
enum class UsbPcmEncoding(
    val nativeId: Int,
    val bytesPerSample: Int,
    /** Integer resolution the samples can carry exactly; float carries a 24-bit mantissa. */
    val significantBits: Int,
    val label: String,
) {
    PCM_16(1, 2, 16, "16-bit"),
    PCM_24(2, 3, 24, "24-bit"),
    PCM_32(3, 4, 32, "32-bit"),
    PCM_FLOAT(4, 4, 24, "32-bit float"),
}

data class UsbPcmRequest(
    val sampleRateHz: Int,
    val channelCount: Int,
    val encoding: UsbPcmEncoding,
    val dop: Boolean = false,
) {
    val bytesPerFrame: Int get() = channelCount * encoding.bytesPerSample
    val label: String
        get() = if (dop) {
            "${Dsd.label(sampleRateHz * 16)} as DoP · $channelCount ch"
        } else {
            "${sampleRateHz / 1_000.0} kHz · ${encoding.label} · $channelCount ch"
        }
}

/** A path from the streaming terminal to one UAC2 clock source, through an optional clock selector. */
data class UsbClockPath(
    val clockSourceId: Int,
    val selectorId: Int = 0,
    val selectorPin: Int = 0,
)

/** How a source stream is delivered: which alternate setting, at what hardware rate, on which clock. */
data class UsbOutputPlan(
    val format: UsbAudioFormat,
    val sourceRateHz: Int,
    val outputRateHz: Int,
    val clockPath: UsbClockPath?,
    val sourceChannelCount: Int = format.channelCount,
) {
    val resampling: Boolean get() = sourceRateHz != outputRateHz
    val channelMixing: Boolean get() = sourceChannelCount != format.channelCount
}

data class UsbDirectStreamRequest(
    val pcm: UsbPcmRequest,
    val plan: UsbOutputPlan,
    val bufferProfile: UsbBufferProfile,
    val resamplerQuality: UsbResamplerQuality,
    val keepAliveWhilePaused: Boolean,
)

data class UsbDirectStreamStats(
    val writtenFrames: Long = 0,
    val playedFrames: Long = 0,
    val bufferedFrames: Long = 0,
    val underrunCount: Long = 0,
    val packetErrorCount: Long = 0,
    val shortTransferCount: Long = 0,
    val feedbackErrorCount: Long = 0,
    val measuredRateMilliHz: Long = 0,
    val driftPpm: Long = 0,
    val lastNativeError: Int = 0,
    /** Samples that could not be delivered bit for bit (resampling, volume or narrowing). */
    val inexactSampleCount: Long = 0,
    val resampling: Boolean = false,
    val kernelDriverDetached: Boolean = false,
    val feedbackMode: UsbFeedbackMode = UsbFeedbackMode.NONE,
    val highSpeed: Boolean = false,
    val clockReadbackRateHz: Int = 0,
)

enum class UsbFeedbackMode(val label: String) {
    NONE("Nominal rate (synchronous or adaptive)"),
    EXPLICIT("Feedback endpoint"),
    IMPLICIT("Implicit feedback from the DAC's capture stream"),
}

/** What the DAC reports after a clock check: the rate playback expects, and what the hardware actually runs. */
data class DacClockReport(
    val expectedHz: Int,
    val readbackHz: Int,
    val repaired: Boolean,
    val error: Int = 0,
) {
    val matches: Boolean get() = readbackHz > 0 && readbackHz == expectedHz
}

class ExternalAudioStreamException(
    val error: ExternalAudioError,
) : Exception(error.toString())

interface ExternalAudioStream {
    val sampleRateHz: Int
    /** Hardware rate the DAC clock runs at; differs from [sampleRateHz] only while resampling. */
    val outputSampleRateHz: Int
    val channelCount: Int
    val bytesPerFrame: Int
    val bufferSizeInFrames: Long
    /** Also true when the manager closed the stream because its device went away. */
    val isReleased: Boolean

    @Throws(ExternalAudioStreamException::class)
    fun play()
    fun pause()
    fun write(buffer: ByteBuffer): Int
    fun flush()
    /** Plays out everything written so far; playback then idles until flushed. */
    fun drain()
    fun setVolume(volume: Float)
    fun release()
    fun positionUs(): Long
    fun isStalled(): Boolean
    fun isDrained(): Boolean
    fun stats(): UsbDirectStreamStats
}

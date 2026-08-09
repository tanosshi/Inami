package com.tanos.inami.externalaudio

import com.tanos.inami.model.UsbBufferProfile
import java.nio.ByteBuffer

data class UsbPcmRequest(
    val sampleRateHz: Int,
    val channelCount: Int,
    val bytesPerSampleSlot: Int,
    val validBitsPerSample: Int,
)

data class UsbDirectStreamRequest(
    val pcm: UsbPcmRequest,
    val bufferProfile: UsbBufferProfile,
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
)

class ExternalAudioStreamException(
    val error: ExternalAudioError,
) : Exception(error.toString())

interface ExternalAudioStream {
    val sampleRateHz: Int
    val channelCount: Int
    val bytesPerFrame: Int
    val bufferSizeInFrames: Long

    fun play()
    fun pause()
    fun write(buffer: ByteBuffer): Int
    fun flush()
    fun stop()
    fun release()
    fun positionUs(): Long
    fun isStalled(): Boolean
    fun stats(): UsbDirectStreamStats
}

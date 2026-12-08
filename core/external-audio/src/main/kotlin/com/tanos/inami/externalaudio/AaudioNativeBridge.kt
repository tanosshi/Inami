package com.tanos.inami.externalaudio

import java.nio.ByteBuffer

/** JNI entry points for the exclusive AAudio pass; the status layout is documented in aaudio_output.cpp. */
internal object AaudioNativeBridge {
    val available: Boolean = runCatching { System.loadLibrary("inami_external_audio") }.isSuccess

    fun open(
        sampleRateHz: Int,
        channelCount: Int,
        encoding: UsbPcmEncoding,
        framesPerBurst: Int,
    ): AaudioOpenResult {
        if (!available) return AaudioOpenResult(handle = 0L, grant = null, errorCode = ERROR_NATIVE_UNAVAILABLE)
        val status = LongArray(STATUS_COUNT)
        val handle = nativeOpen(sampleRateHz, channelCount, encoding.nativeId, framesPerBurst, status)
        return AaudioOpenResult(
            handle = handle,
            grant = AaudioGrant(
                sharingMode = status[STATUS_SHARING_MODE].toInt(),
                format = status[STATUS_FORMAT].toInt(),
                sampleRateHz = status[STATUS_SAMPLE_RATE].toInt(),
                channelCount = status[STATUS_CHANNEL_COUNT].toInt(),
                deviceId = status[STATUS_DEVICE_ID].toInt(),
                performanceMode = status[STATUS_PERFORMANCE_MODE].toInt(),
                bufferCapacityFrames = status[STATUS_BUFFER_CAPACITY].toInt(),
                framesPerBurst = status[STATUS_FRAMES_PER_BURST].toInt(),
            ),
            errorCode = status[STATUS_ERROR].toInt(),
        )
    }

    fun write(handle: Long, buffer: ByteBuffer): Int {
        check(buffer.isDirect) { "AAudio output requires a direct ByteBuffer" }
        return nativeWrite(handle, buffer, buffer.position(), buffer.remaining())
    }

    fun play(handle: Long) = nativePlay(handle)

    fun pause(handle: Long) = nativePause(handle)

    fun flush(handle: Long) = nativeFlush(handle)

    fun drain(handle: Long) = nativeDrain(handle)

    fun setVolume(handle: Long, volume: Float) = nativeSetVolume(handle, volume)

    fun release(handle: Long) = nativeRelease(handle)

    fun positionFrames(handle: Long): Long = nativePositionFrames(handle)

    fun isStalled(handle: Long): Boolean = nativeIsStalled(handle)

    fun stats(handle: Long): LongArray = nativeStats(handle)

    private external fun nativeOpen(
        sampleRateHz: Int,
        channelCount: Int,
        encoding: Int,
        framesPerBurst: Int,
        status: LongArray,
    ): Long

    private external fun nativeWrite(handle: Long, buffer: ByteBuffer, offset: Int, length: Int): Int

    private external fun nativePlay(handle: Long)

    private external fun nativePause(handle: Long)

    private external fun nativeFlush(handle: Long)

    private external fun nativeDrain(handle: Long)

    private external fun nativeSetVolume(handle: Long, volume: Float)

    private external fun nativeRelease(handle: Long)

    private external fun nativePositionFrames(handle: Long): Long

    private external fun nativeIsStalled(handle: Long): Boolean

    private external fun nativeStats(handle: Long): LongArray

    /** What Android actually granted after the stream was opened. */
    data class AaudioGrant(
        val sharingMode: Int,
        val format: Int,
        val sampleRateHz: Int,
        val channelCount: Int,
        val deviceId: Int,
        val performanceMode: Int,
        val bufferCapacityFrames: Int,
        val framesPerBurst: Int,
    )

    data class AaudioOpenResult(val handle: Long, val grant: AaudioGrant?, val errorCode: Int)

    // AAudio constants used to read the grant back.
    const val SHARING_MODE_EXCLUSIVE = 0
    const val FORMAT_PCM_I16 = 1
    const val FORMAT_PCM_FLOAT = 2
    const val FORMAT_PCM_I32 = 4

    const val ERROR_NATIVE_UNAVAILABLE = -10_001
    const val ERROR_ACCESS_DENIED = -13

    private const val STATUS_ERROR = 0
    private const val STATUS_SHARING_MODE = 1
    private const val STATUS_FORMAT = 2
    private const val STATUS_SAMPLE_RATE = 3
    private const val STATUS_CHANNEL_COUNT = 4
    private const val STATUS_DEVICE_ID = 5
    private const val STATUS_PERFORMANCE_MODE = 6
    private const val STATUS_BUFFER_CAPACITY = 7
    private const val STATUS_FRAMES_PER_BURST = 8
    private const val STATUS_COUNT = 9
}

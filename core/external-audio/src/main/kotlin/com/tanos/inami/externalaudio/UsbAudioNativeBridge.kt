package com.tanos.inami.externalaudio

import java.nio.ByteBuffer

internal object UsbAudioNativeBridge {
    val available: Boolean = runCatching {
        System.loadLibrary("inami_external_audio")
        true
    }.getOrDefault(false)

    fun probe(
        fileDescriptor: Int,
        format: UsbAudioFormat,
    ): NativeProbeResult {
        if (!available) return NativeProbeResult(ERROR_NATIVE_UNAVAILABLE, false, false, false)
        val result = nativeProbe(
            fileDescriptor,
            format.interfaceNumber,
            format.alternateSetting,
            format.endpointAddress,
            format.maximumPacketSize,
            format.interval,
            format.audioControlInterfaceNumber ?: format.interfaceNumber,
            format.clockSourceId ?: 0,
            format.usbAudioClassVersion ?: 0,
            format.sampleRatesHz.firstOrNull() ?: DEFAULT_PROBE_SAMPLE_RATE,
            format.channelCount * format.subslotSizeBytes,
        )
        return NativeProbeResult(
            code = result.getOrElse(0) { ERROR_NATIVE_FAILURE },
            interfaceClaimed = result.getOrElse(1) { 0 } == 1,
            alternateSettingSelected = result.getOrElse(2) { 0 } == 1,
            isochronousSubmissionVerified = result.getOrElse(3) { 0 } == 1,
        )
    }

    fun open(
        fileDescriptor: Int,
        format: UsbAudioFormat,
        sampleRateHz: Int,
        ringBufferFrames: Int,
        packetsPerUrb: Int,
        urbCount: Int,
    ): Long {
        if (!available) return ERROR_NATIVE_UNAVAILABLE.toLong()
        return nativeOpen(
            fileDescriptor,
            format.interfaceNumber,
            format.alternateSetting,
            format.endpointAddress,
            format.maximumPacketSize,
            format.interval,
            format.audioControlInterfaceNumber ?: format.interfaceNumber,
            format.clockSourceId ?: 0,
            format.feedbackEndpointAddress ?: 0,
            format.feedbackMaximumPacketSize,
            format.usbAudioClassVersion ?: 0,
            sampleRateHz,
            format.channelCount,
            format.subslotSizeBytes,
            ringBufferFrames,
            packetsPerUrb,
            urbCount,
        )
    }

    fun write(handle: Long, buffer: ByteBuffer): Int {
        check(buffer.isDirect) { "USB output requires a direct ByteBuffer" }
        return nativeWrite(handle, buffer, buffer.position(), buffer.remaining())
    }

    external fun nativePlay(handle: Long)
    external fun nativePause(handle: Long)
    external fun nativeFlush(handle: Long)
    external fun nativeStop(handle: Long)
    external fun nativeRelease(handle: Long)
    external fun nativePositionFrames(handle: Long): Long
    external fun nativeBufferedFrames(handle: Long): Long
    external fun nativeIsStalled(handle: Long): Boolean
    external fun nativeStats(handle: Long): LongArray

    private external fun nativeProbe(
        fileDescriptor: Int,
        interfaceNumber: Int,
        alternateSetting: Int,
        endpointAddress: Int,
        maximumPacketSize: Int,
        interval: Int,
        audioControlInterfaceNumber: Int,
        clockSourceId: Int,
        usbAudioClassVersion: Int,
        sampleRateHz: Int,
        bytesPerFrame: Int,
    ): IntArray

    private external fun nativeOpen(
        fileDescriptor: Int,
        interfaceNumber: Int,
        alternateSetting: Int,
        endpointAddress: Int,
        maximumPacketSize: Int,
        interval: Int,
        audioControlInterfaceNumber: Int,
        clockSourceId: Int,
        feedbackEndpointAddress: Int,
        feedbackMaximumPacketSize: Int,
        usbAudioClassVersion: Int,
        sampleRateHz: Int,
        channelCount: Int,
        bytesPerSampleSlot: Int,
        ringBufferFrames: Int,
        packetsPerUrb: Int,
        urbCount: Int,
    ): Long

    private external fun nativeWrite(
        handle: Long,
        buffer: ByteBuffer,
        offset: Int,
        length: Int,
    ): Int

    data class NativeProbeResult(
        val code: Int,
        val interfaceClaimed: Boolean,
        val alternateSettingSelected: Boolean,
        val isochronousSubmissionVerified: Boolean,
    )

    private const val DEFAULT_PROBE_SAMPLE_RATE = 48_000
    private const val ERROR_NATIVE_UNAVAILABLE = -10_001
    private const val ERROR_NATIVE_FAILURE = -10_002
}

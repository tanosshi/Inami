package com.tanos.inami.externalaudio

import com.tanos.inami.model.UsbResamplerQuality
import java.nio.ByteBuffer

internal object UsbAudioNativeBridge {
    val available: Boolean = runCatching {
        System.loadLibrary("soxr")
        System.loadLibrary("inami_external_audio")
        true
    }.getOrDefault(false)

    fun probe(
        fileDescriptor: Int,
        format: UsbAudioFormat,
        sampleRateHz: Int,
        clockPath: UsbClockPath?,
        clockSourceIds: IntArray,
    ): NativeProbeResult {
        if (!available) return NativeProbeResult(ERROR_NATIVE_UNAVAILABLE, false, false, false, false, emptyMap())
        val result = nativeProbe(
            fileDescriptor,
            format.interfaceNumber,
            format.alternateSetting,
            format.endpointAddress,
            format.maximumPacketSize,
            format.interval,
            format.audioControlInterfaceNumber ?: format.interfaceNumber,
            format.usbAudioClassVersion ?: 0,
            clockSourceIds,
            clockPath?.clockSourceId ?: 0,
            clockPath?.selectorId ?: 0,
            clockPath?.selectorPin ?: 0,
            sampleRateHz,
            format.channelCount * format.subslotSizeBytes,
        )
        val rangeCount = result.getOrElse(PROBE_RANGE_COUNT) { 0 }
        val ranges = (0 until rangeCount).mapNotNull { index ->
            val base = PROBE_HEADER_SIZE + index * 4
            if (base + 3 >= result.size) return@mapNotNull null
            result[base] to ClockRange(result[base + 1], result[base + 2], result[base + 3])
        }
        return NativeProbeResult(
            code = result.getOrElse(PROBE_CODE) { ERROR_NATIVE_FAILURE },
            interfaceClaimed = result.getOrElse(PROBE_CLAIMED) { 0 } == 1,
            alternateSettingSelected = result.getOrElse(PROBE_ALTERNATE) { 0 } == 1,
            isochronousSubmissionVerified = result.getOrElse(PROBE_SUBMITTED) { 0 } == 1,
            kernelDriverDetached = result.getOrElse(PROBE_DETACHED) { 0 } == 1,
            clockSourceRates = ranges.groupBy({ it.first }, { it.second })
                .mapValues { (_, values) -> expandRanges(values) }
                .filterValues { it.isNotEmpty() },
        )
    }

    fun open(fileDescriptor: Int, request: UsbDirectStreamRequest, profile: NativeBufferProfile): Long {
        if (!available) return ERROR_NATIVE_UNAVAILABLE.toLong()
        val plan = request.plan
        val format = plan.format
        return nativeOpen(
            fileDescriptor,
            format.interfaceNumber,
            format.alternateSetting,
            format.endpointAddress,
            format.maximumPacketSize,
            format.interval,
            format.audioControlInterfaceNumber ?: format.interfaceNumber,
            format.usbAudioClassVersion ?: 0,
            plan.clockPath?.clockSourceId ?: 0,
            plan.clockPath?.selectorId ?: 0,
            plan.clockPath?.selectorPin ?: 0,
            format.feedbackEndpointAddress ?: 0,
            format.feedbackMaximumPacketSize,
            plan.sourceRateHz,
            plan.outputRateHz,
            request.pcm.channelCount,
            request.pcm.encoding.nativeId,
            format.subslotSizeBytes,
            format.bitDepth,
            if (request.resamplerQuality == UsbResamplerQuality.HIGH) 0 else 1,
            profile.ringBufferFrames,
            profile.packetsPerUrb,
            profile.urbCount,
            request.keepAliveWhilePaused,
            request.pcm.dop,
        )
    }

    fun write(handle: Long, buffer: ByteBuffer): Int {
        check(buffer.isDirect) { "USB output requires a direct ByteBuffer" }
        return nativeWrite(handle, buffer, buffer.position(), buffer.remaining())
    }

    /** Expands UAC2 GET RANGE triplets into the discrete rates worth offering. */
    fun expandRanges(ranges: List<ClockRange>): Set<Int> = buildSet {
        for (range in ranges) {
            if (range.minimum <= 0 || range.maximum < range.minimum) continue
            if (range.minimum == range.maximum) {
                add(range.minimum)
                continue
            }
            UsbOutputPlanner.STANDARD_RATES_HZ.filterTo(this) { rate ->
                rate in range.minimum..range.maximum &&
                    (range.resolution <= 0 || (rate - range.minimum) % range.resolution == 0)
            }
        }
    }

    /** Hands interfaces back to snd-usb-audio so Android can use the DAC again. */
    fun reattachKernelDrivers(fileDescriptor: Int, interfaces: IntArray) {
        if (available) nativeReattachKernelDrivers(fileDescriptor, interfaces)
    }

    external fun nativeCreateDsdConverter(dsdRate: Int, channels: Int, pcmRate: Int, gain: Float, limiter: Boolean): Long
    external fun nativeDsdProcess(
        handle: Long,
        input: ByteBuffer,
        inputOffset: Int,
        byteFrames: Int,
        output: ByteBuffer,
        outputCapacityFrames: Int,
    ): Int
    external fun nativeDsdTaps(handle: Long): Int
    external fun nativeDsdReset(handle: Long)
    external fun nativeDsdRelease(handle: Long)

    external fun nativeCreateConverter(inputRateHz: Int, outputRateHz: Int, channelCount: Int, quality: Int): Long

    external fun nativePlay(handle: Long)
    external fun nativePause(handle: Long)
    external fun nativeFlush(handle: Long)
    external fun nativeDrain(handle: Long)
    external fun nativeSetVolume(handle: Long, volume: Float)
    external fun nativeRelease(handle: Long)
    external fun nativePositionFrames(handle: Long): Long
    external fun nativeIsStalled(handle: Long): Boolean
    external fun nativeIsDrained(handle: Long): Boolean
    external fun nativeStats(handle: Long): LongArray

    private external fun nativeProbe(
        fileDescriptor: Int,
        interfaceNumber: Int,
        alternateSetting: Int,
        endpointAddress: Int,
        maximumPacketSize: Int,
        interval: Int,
        audioControlInterfaceNumber: Int,
        usbAudioClassVersion: Int,
        clockSourceIds: IntArray,
        clockSourceId: Int,
        clockSelectorId: Int,
        clockSelectorPin: Int,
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
        usbAudioClassVersion: Int,
        clockSourceId: Int,
        clockSelectorId: Int,
        clockSelectorPin: Int,
        feedbackEndpointAddress: Int,
        feedbackMaximumPacketSize: Int,
        sourceRateHz: Int,
        outputRateHz: Int,
        channelCount: Int,
        sourceEncoding: Int,
        slotBytes: Int,
        validBits: Int,
        resamplerQuality: Int,
        ringBufferFrames: Int,
        packetsPerUrb: Int,
        urbCount: Int,
        keepAliveWhilePaused: Boolean,
        dop: Boolean,
    ): Long

    private external fun nativeReattachKernelDrivers(fileDescriptor: Int, interfaces: IntArray)

    private external fun nativeWrite(
        handle: Long,
        buffer: ByteBuffer,
        offset: Int,
        length: Int,
    ): Int

    data class ClockRange(val minimum: Int, val maximum: Int, val resolution: Int)

    data class NativeBufferProfile(
        val ringBufferFrames: Int,
        val packetsPerUrb: Int,
        val urbCount: Int,
    )

    data class NativeProbeResult(
        val code: Int,
        val interfaceClaimed: Boolean,
        val alternateSettingSelected: Boolean,
        val isochronousSubmissionVerified: Boolean,
        val kernelDriverDetached: Boolean,
        val clockSourceRates: Map<Int, Set<Int>>,
    )

    // Layouts shared with jni_bridge.cpp / usb_audio_engine.h.
    private const val PROBE_CODE = 0
    private const val PROBE_CLAIMED = 1
    private const val PROBE_ALTERNATE = 2
    private const val PROBE_SUBMITTED = 3
    private const val PROBE_DETACHED = 4
    private const val PROBE_RANGE_COUNT = 5
    private const val PROBE_HEADER_SIZE = 6
    const val STAT_WRITTEN = 0
    const val STAT_PLAYED = 1
    const val STAT_BUFFERED = 2
    const val STAT_UNDERRUNS = 3
    const val STAT_PACKET_ERRORS = 4
    const val STAT_SHORT_TRANSFERS = 5
    const val STAT_LAST_ERROR = 6
    const val STAT_FEEDBACK_ERRORS = 7
    const val STAT_MEASURED_RATE = 8
    const val STAT_DRIFT = 9
    const val STAT_INEXACT = 10
    const val STAT_RESAMPLING = 11
    const val STAT_DETACHED = 12
    const val ERROR_NATIVE_UNAVAILABLE = -10_001
    private const val ERROR_NATIVE_FAILURE = -10_002
}

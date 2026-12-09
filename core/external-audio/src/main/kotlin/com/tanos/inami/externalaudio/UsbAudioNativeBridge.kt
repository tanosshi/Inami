package com.tanos.inami.externalaudio

import com.tanos.inami.model.UsbResamplerQuality
import java.nio.ByteBuffer

internal object UsbAudioNativeBridge {
    val available: Boolean = runCatching {
        System.loadLibrary("soxr")
        System.loadLibrary("inami_external_audio")
        true
    }.getOrDefault(false)

    val driverVersion: String? by lazy { if (available) nativeDriverVersion() else null }

    fun probe(
        fileDescriptor: Int,
        capabilities: UsbAudioCapabilities,
        format: UsbAudioFormat,
        sampleRateHz: Int,
        clockPath: UsbClockPath?,
        clockSourceIds: IntArray,
    ): NativeProbeResult {
        if (!available) return NativeProbeResult(ERROR_NATIVE_UNAVAILABLE, false, false, false, false, null, emptyMap())
        val config = Config.describe(capabilities, format, clockPath)
        config[Config.CHANNELS] = format.channelCount
        config[Config.SLOT_BYTES] = format.subslotSizeBytes
        val result = nativeProbe(fileDescriptor, config, clockSourceIds, sampleRateHz)
        val rangeCount = result.getOrElse(PROBE_RANGE_COUNT) { 0 }
        val ranges = (0 until rangeCount).mapNotNull { index ->
            val base = PROBE_HEADER_SIZE + index * 4
            if (base + 3 >= result.size) return@mapNotNull null
            result[base] to ClockRange(result[base + 1], result[base + 2], result[base + 3])
        }
        val claimed = result.getOrElse(PROBE_CLAIMED) { 0 } == 1
        return NativeProbeResult(
            code = result.getOrElse(PROBE_CODE) { ERROR_NATIVE_FAILURE },
            interfaceClaimed = claimed,
            alternateSettingSelected = result.getOrElse(PROBE_ALTERNATE) { 0 } == 1,
            isochronousSubmissionVerified = result.getOrElse(PROBE_SUBMITTED) { 0 } == 1,
            kernelDriverDetached = result.getOrElse(PROBE_DETACHED) { 0 } == 1,
            highSpeed = if (claimed) result.getOrElse(PROBE_HIGH_SPEED) { 1 } == 1 else null,
            clockSourceRates = ranges.groupBy({ it.first }, { it.second })
                .mapValues { (_, values) -> expandRanges(values) }
                .filterValues { it.isNotEmpty() },
        )
    }

    /**
     * Engine handles are heap pointers, which carry a tag in their top byte on arm64 Android and so read as negative
     * numbers; failures therefore come back as a zero handle with the error code reported separately.
     */
    fun open(
        fileDescriptor: Int,
        capabilities: UsbAudioCapabilities,
        request: UsbDirectStreamRequest,
        profile: NativeBufferProfile,
        claimedInterfaces: IntArray = IntArray(0),
    ): NativeOpenResult {
        if (!available) return NativeOpenResult(0L, ERROR_NATIVE_UNAVAILABLE)
        val plan = request.plan
        val format = plan.format
        val config = Config.describe(capabilities, format, plan.clockPath)
        format.feedbackEndpointAddress?.let { address ->
            config[Config.FEEDBACK_ENDPOINT] = address
            config[Config.FEEDBACK_MAX_PACKET] = format.feedbackMaximumPacketSize
        }
        format.implicitFeedback?.let { implicit ->
            config[Config.IMPLICIT_INTERFACE] = implicit.interfaceNumber
            config[Config.IMPLICIT_ALTERNATE] = implicit.alternateSetting
            config[Config.IMPLICIT_ENDPOINT] = implicit.endpointAddress
            config[Config.IMPLICIT_MAX_PACKET] = implicit.maximumPacketSize
            config[Config.IMPLICIT_INTERVAL] = implicit.interval
            config[Config.IMPLICIT_FRAME_BYTES] = implicit.frameBytes
        }
        config[Config.SOURCE_RATE] = plan.sourceRateHz
        config[Config.OUTPUT_RATE] = plan.outputRateHz
        config[Config.CHANNELS] = format.channelCount
        config[Config.SOURCE_CHANNELS] = request.pcm.channelCount
        config[Config.SOURCE_ENCODING] = request.pcm.encoding.nativeId
        config[Config.SLOT_BYTES] = format.subslotSizeBytes
        config[Config.VALID_BITS] = format.bitDepth
        config[Config.RESAMPLER_QUALITY] = if (request.resamplerQuality == UsbResamplerQuality.HIGH) 0 else 1
        config[Config.RING_FRAMES] = profile.ringBufferFrames
        config[Config.PACKETS_PER_URB] = profile.packetsPerUrb
        config[Config.URB_COUNT] = profile.urbCount
        config[Config.KEEP_ALIVE] = if (request.keepAliveWhilePaused) 1 else 0
        config[Config.DOP] = if (request.pcm.dop) 1 else 0
        val status = IntArray(1)
        val handle = nativeOpen(fileDescriptor, config, status, claimedInterfaces)
        return if (handle != 0L) {
            NativeOpenResult(handle, 0)
        } else {
            NativeOpenResult(0L, status[0].takeIf { it != 0 } ?: ERROR_NATIVE_FAILURE)
        }
    }

    /** Force-claims interfaces for the stream; returns one errno per interface, 0 when claimed. */
    fun claimInterfaces(fileDescriptor: Int, interfaces: IntArray): IntArray =
        if (available && interfaces.isNotEmpty()) nativeClaimInterfaces(fileDescriptor, interfaces) else IntArray(0)

    fun releaseInterfaces(fileDescriptor: Int, interfaces: IntArray, reattach: Boolean) {
        if (available && interfaces.isNotEmpty()) nativeReleaseInterfaces(fileDescriptor, interfaces, reattach)
    }

    /** Driver currently bound to each interface; an empty name means no driver. */
    fun interfaceOwners(fileDescriptor: Int, interfaces: IntArray): Map<Int, String> {
        if (!available || interfaces.isEmpty()) return emptyMap()
        val owners = runCatching { nativeInterfaceOwners(fileDescriptor, interfaces) }.getOrNull() ?: return emptyMap()
        return interfaces.indices.mapNotNull { index ->
            owners.getOrNull(index)?.takeIf(String::isNotBlank)?.let { interfaces[index] to it }
        }.toMap()
    }

    fun claimedInterfaces(format: UsbAudioFormat): IntArray = listOfNotNull(
        format.interfaceNumber,
        format.audioControlInterfaceNumber,
        format.implicitFeedback?.interfaceNumber,
    ).distinct().toIntArray()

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

    /** The rate the DAC's clock is actually running at; 0 when the control is not readable. */
    external fun nativeClockReadback(handle: Long): Int

    /** Re-programs the clock to the stream's rate; returns the fresh readback or a negative errno. */
    external fun nativeRepairClock(handle: Long): Int

    private external fun nativeProbe(
        fileDescriptor: Int,
        config: IntArray,
        clockSourceIds: IntArray,
        sampleRateHz: Int,
    ): IntArray

    private external fun nativeDriverVersion(): String

    private external fun nativeOpen(
        fileDescriptor: Int,
        config: IntArray,
        status: IntArray,
        claimedInterfaces: IntArray,
    ): Long

    private external fun nativeClaimInterfaces(fileDescriptor: Int, interfaces: IntArray): IntArray

    private external fun nativeReleaseInterfaces(fileDescriptor: Int, interfaces: IntArray, reattach: Boolean)

    private external fun nativeInterfaceOwners(fileDescriptor: Int, interfaces: IntArray): Array<String>

    private external fun nativeReattachKernelDrivers(fileDescriptor: Int, interfaces: IntArray)

    private external fun nativeWrite(
        handle: Long,
        buffer: ByteBuffer,
        offset: Int,
        length: Int,
    ): Int

    data class NativeOpenResult(val handle: Long, val code: Int)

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
        val highSpeed: Boolean?,
        val clockSourceRates: Map<Int, Set<Int>>,
    )

    /** Stream description handed to native code; indexes match ConfigField in jni_bridge.cpp. */
    internal object Config {
        const val INTERFACE = 0
        const val ALTERNATE = 1
        const val ENDPOINT = 2
        const val MAX_PACKET = 3
        const val INTERVAL = 4
        const val CONTROL_INTERFACE = 5
        const val CLASS_VERSION = 6
        const val CLOCK_SOURCE = 7
        const val CLOCK_SELECTOR = 8
        const val CLOCK_SELECTOR_PIN = 9
        const val CLOCK_SELECTOR_PINS = 10
        const val CLOCK_FLAGS = 11
        const val QUIRKS = 12
        const val FEEDBACK_ENDPOINT = 13
        const val FEEDBACK_MAX_PACKET = 14
        const val IMPLICIT_INTERFACE = 15
        const val IMPLICIT_ALTERNATE = 16
        const val IMPLICIT_ENDPOINT = 17
        const val IMPLICIT_MAX_PACKET = 18
        const val IMPLICIT_INTERVAL = 19
        const val IMPLICIT_FRAME_BYTES = 20
        const val SOURCE_RATE = 21
        const val OUTPUT_RATE = 22
        const val CHANNELS = 23
        const val SOURCE_ENCODING = 24
        const val SLOT_BYTES = 25
        const val VALID_BITS = 26
        const val RESAMPLER_QUALITY = 27
        const val RING_FRAMES = 28
        const val PACKETS_PER_URB = 29
        const val URB_COUNT = 30
        const val KEEP_ALIVE = 31
        const val DOP = 32
        const val SOURCE_CHANNELS = 33
        const val SIZE = 34

        // Bits of CLOCK_FLAGS, matching clock_flag in usb_quirks.h.
        const val SOURCE_FREQUENCY_WRITABLE = 1 shl 0
        const val SOURCE_VALIDITY_READABLE = 1 shl 1
        const val SELECTOR_READABLE = 1 shl 2
        const val SELECTOR_WRITABLE = 1 shl 3
        const val UAC1_RATE_CONTROL = 1 shl 4
        const val SOURCE_INTERNAL_FIXED = 1 shl 5
        const val SINGLE_RATE = 1 shl 6
        const val DESCRIBED = 1 shl 7

        fun describe(capabilities: UsbAudioCapabilities, format: UsbAudioFormat, path: UsbClockPath?): IntArray {
            val config = IntArray(SIZE)
            config[INTERFACE] = format.interfaceNumber
            config[ALTERNATE] = format.alternateSetting
            config[ENDPOINT] = format.endpointAddress
            config[MAX_PACKET] = format.maximumPacketSize
            config[INTERVAL] = format.interval
            config[CONTROL_INTERFACE] = format.audioControlInterfaceNumber ?: format.interfaceNumber
            config[CLASS_VERSION] = format.usbAudioClassVersion ?: 0
            config[CLOCK_SOURCE] = path?.clockSourceId ?: 0
            config[CLOCK_SELECTOR] = path?.selectorId ?: 0
            config[CLOCK_SELECTOR_PIN] = path?.selectorPin ?: 0
            config[CLOCK_SELECTOR_PINS] = path?.selectorId?.let { capabilities.clockSelectors[it]?.pins } ?: 0
            config[CLOCK_FLAGS] = clockFlags(capabilities, format, path)
            config[QUIRKS] = capabilities.quirkFlags
            return config
        }

        fun clockFlags(capabilities: UsbAudioCapabilities, format: UsbAudioFormat, path: UsbClockPath?): Int {
            if ((format.usbAudioClassVersion ?: 0) < 0x0200) {
                var flags = DESCRIBED
                if (format.sampleRateControl) flags = flags or UAC1_RATE_CONTROL
                if (format.sampleRatesHz.size == 1 && format.continuousRateRange == null) flags = flags or SINGLE_RATE
                return flags
            }
            val source = path?.let { capabilities.clockSources[it.clockSourceId] } ?: return 0
            val selector = path.selectorId.takeIf { it > 0 }?.let(capabilities.clockSelectors::get)
            if (path.selectorId > 0 && selector == null) return 0
            var flags = DESCRIBED
            if (source.frequencyWritable) flags = flags or SOURCE_FREQUENCY_WRITABLE
            if (source.validityReadable) flags = flags or SOURCE_VALIDITY_READABLE
            if (source.internalFixed) flags = flags or SOURCE_INTERNAL_FIXED
            if (capabilities.clockSourceRates[source.id]?.size == 1) flags = flags or SINGLE_RATE
            if (selector?.readable == true) flags = flags or SELECTOR_READABLE
            if (selector?.writable == true) flags = flags or SELECTOR_WRITABLE
            return flags
        }
    }

    // Layouts shared with jni_bridge.cpp / usb_audio_engine.h.
    private const val PROBE_CODE = 0
    private const val PROBE_CLAIMED = 1
    private const val PROBE_ALTERNATE = 2
    private const val PROBE_SUBMITTED = 3
    private const val PROBE_DETACHED = 4
    private const val PROBE_HIGH_SPEED = 5
    private const val PROBE_RANGE_COUNT = 7
    private const val PROBE_HEADER_SIZE = 8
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
    const val STAT_FEEDBACK_MODE = 13
    const val STAT_HIGH_SPEED = 14
    const val STAT_CLOCK_READBACK = 15
    const val STAT_CLOCK_REPAIRS = 16
    const val ERROR_NATIVE_UNAVAILABLE = -10_001
    private const val ERROR_NATIVE_FAILURE = -10_002
}

package com.tanos.inami.externalaudio.lab

internal enum class DacSync { ADAPTIVE, SYNCHRONOUS, ASYNC_EXPLICIT, ASYNC_IMPLICIT }

internal enum class AlternateKind { PCM, IEEE_FLOAT, RAW_DSD }

internal data class DacAlternate(
    val number: Int,
    val subslotBytes: Int,
    val bits: Int,
    val kind: AlternateKind = AlternateKind.PCM,
    /** Its endpoint has no room for higher rates, as on many DACs whose deepest format stops early. */
    val maximumRate: Int = Int.MAX_VALUE,
    /** Channels when they differ from the rest of the DAC, as on interfaces that give some up at high rates. */
    val channels: Int? = null,
    val captureChannels: Int? = null,
    val onlyRates: Set<Int>? = null,
    val packetBytes: Int? = null,
)

internal sealed interface DacFault {
    /** Reports a rate it does not run; Linux only warns about this, so playback must go on. */
    data object WrongRateReadback : DacFault
    data object StalledRateReadback : DacFault
    data object StalledRateRange : DacFault
    data object ClockNeverValid : DacFault
    data class ClockSettles(val milliseconds: Int) : DacFault
    data class SlowControl(val milliseconds: Int) : DacFault
    data class StalledAlternate(val number: Int) : DacFault
    data object GarbageFeedback : DacFault
    data object EmptyFeedback : DacFault
    /** 10.14 feedback values on a high-speed bus, where 16.16 is expected. */
    data object FeedbackInFullSpeedLayout : DacFault
    /** The first feedback values are nonsense that fits another number format, as on Playback Designs DACs. */
    data object BogusFirstFeedback : DacFault
    /** Some transfers are reported lost on the bus, the first one of every stream included. */
    data class LostPackets(val every: Int) : DacFault
    /** The clock falls back to another rate in the middle of a song. */
    data class ClockDrops(val afterFrames: Int) : DacFault
    data class Unplugged(val afterFrames: Int) : DacFault
    data class Frozen(val afterFrames: Int) : DacFault
}

internal data class DacSpec(
    val vendorId: Int,
    val productId: Int,
    val highSpeed: Boolean,
    val uac2: Boolean,
    val sync: DacSync,
    val interval: Int,
    val channels: Int,
    val alternates: List<DacAlternate>,
    val rates: List<Int>,
    val dualCrystal: Boolean,
    val driftPpm: Int,
    val fault: DacFault?,
    /** UAC2 firmware that reports one range from lowest to highest rate instead of a list. */
    val continuousRates: Boolean = false,
    /** Set on DACs that stream over their maker's own USB class. */
    val vendor: VendorProfile? = null,
) {
    /** Firmware that stays silent after a pause in the transfers until its interface is selected again. */
    val mutesAfterStop: Boolean get() = vendorId == 0x001f
    /** Firmware that runs 48 kHz when told 44.1 kHz, and the other way around. */
    val swapsRates: Boolean get() = uac2 && vendorId == 0x3703
    /** Firmware that hangs when asked for its rate. */
    val hangsOnRateRead: Boolean get() = !uac2 && vendorId == 0x0c45
    val lengthPrefix: Boolean get() = vendorId == 0x1686 && productId == 0x00dd
    val fixedClock: Boolean get() = rates.size == 1
    val intervalsPerSecond: Int get() = if (highSpeed) 8_000 shr (interval - 1) else 1_000
    val speed: Int get() = if (highSpeed) 3 else 2

    val usablePcm: List<DacAlternate>
        get() = alternates.filter {
            it.kind == AlternateKind.PCM && it.number != (fault as? DacFault.StalledAlternate)?.number
        }

    val streamingInterface: Int get() = vendor?.streamingInterface ?: STREAMING_INTERFACE
    val captureInterface: Int get() = vendor?.captureInterface ?: CAPTURE_INTERFACE
    val playbackEndpoint: Int get() = vendor?.playbackEndpoint ?: PLAYBACK_ENDPOINT
    val captureEndpoint: Int get() = vendor?.captureEndpoint ?: CAPTURE_ENDPOINT
    val feedbackEndpoint: Int get() = if (vendor == null) FEEDBACK_ENDPOINT else -1

    fun channelsOf(alternate: DacAlternate): Int = alternate.channels ?: channels

    fun runs(alternate: DacAlternate, rate: Int): Boolean =
        rate in rates && rate <= alternate.maximumRate && (alternate.onlyRates == null || rate in alternate.onlyRates)

    fun packetPayload(alternate: DacAlternate, width: Int = channelsOf(alternate)): Int =
        alternate.packetBytes ?: packetPayload(rates.filter { runs(alternate, it) }.max(), alternate.subslotBytes, width)

    /** One spare frame per packet, as real DACs declare, so feedback can ask for more than the nominal rate. */
    fun packetPayload(rate: Int, subslotBytes: Int, width: Int = channels): Int =
        ((rate + intervalsPerSecond - 1) / intervalsPerSecond + 1) * width * subslotBytes + if (lengthPrefix) 4 else 0

    fun fitsBus(rate: Int): Boolean =
        packetPayload(rate, alternates.maxOf(DacAlternate::subslotBytes)) <= if (highSpeed) 3 * 1_024 else 1_023

    companion object {
        const val CONTROL_INTERFACE = 0
        const val STREAMING_INTERFACE = 1
        const val CAPTURE_INTERFACE = 2
        const val PLAYBACK_ENDPOINT = 0x01
        const val FEEDBACK_ENDPOINT = 0x81
        const val CAPTURE_ENDPOINT = 0x82
        const val CLOCK_A = 0x0A
        const val CLOCK_B = 0x0B
        const val CLOCK_SELECTOR = 0x0C
        const val FEATURE_UNIT = 0x0D
        const val INPUT_TERMINAL = 0x02
        const val OUTPUT_TERMINAL = 0x03
        const val CAPTURE_INPUT_TERMINAL = 0x05
        const val CAPTURE_OUTPUT_TERMINAL = 0x06
    }
}

internal fun is44Family(rate: Int): Boolean = rate % 11_025 == 0

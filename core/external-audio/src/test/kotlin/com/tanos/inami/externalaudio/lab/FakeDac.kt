package com.tanos.inami.externalaudio.lab

/** Everything that arrived between one selection of a playback alternate setting and the next. */
internal class DacRecording(val alternate: DacAlternate, val rateHz: Int) {
    private var data = ByteArray(1 shl 16)
    var size = 0
        private set
    var malformedPackets = 0
    var oversizedPackets = 0
    /** Packets that arrived while the clock ran a rate this alternate setting does not carry. */
    var wrongClockPackets = 0
    /** Packets the firmware ignored because the host did not select the interface again after a stop. */
    var mutedPackets = 0
    /** Times the host left the bus empty while streaming: audible on real hardware, but caused by a slow test PC. */
    var hostGaps = 0
    private var levels = DoubleArray(4_096)
    private var levelCount = 0

    fun append(source: ByteArray, offset: Int, length: Int) {
        if (size + length > data.size) data = data.copyOf(maxOf(data.size * 2, size + length))
        source.copyInto(data, size, offset, offset + length)
        size += length
    }

    fun level(value: Double) {
        if (levelCount == levels.size) levels = levels.copyOf(levelCount * 2)
        levels[levelCount++] = value
    }

    /** How far the DAC's buffer moved over the second half of the stream, in frames. */
    fun lateLevelChange(): Double =
        if (levelCount < 200) 0.0 else levels[levelCount - 1] - levels[levelCount / 2]

    fun framesInSecondHalf(channels: Int): Int = size / (channels * alternate.subslotBytes) / 2

    /** Samples as left-justified 32-bit integers, whatever the subslot size. */
    fun samples(): IntArray {
        val bytes = alternate.subslotBytes
        return IntArray(size / bytes) { index ->
            var value = 0
            for (byte in 0 until bytes) value = value or ((data[index * bytes + byte].toInt() and 0xff) shl (byte * 8))
            value shl (32 - bytes * 8)
        }
    }
}

/** The DAC's firmware: control requests, clocks, feedback and the audio it received. Not tied to any transport. */
internal class FakeDac(val spec: DacSpec) {
    class Reply(val data: ByteArray?, val delayMs: Int = 0) {
        val stalled: Boolean get() = data == null
    }

    val descriptors = DacDescriptors(spec)
    private val lock = Any()
    private val clockRates = mutableMapOf(
        DacSpec.CLOCK_A to clockChoices(DacSpec.CLOCK_A).first(),
        DacSpec.CLOCK_B to (clockChoices(DacSpec.CLOCK_B).firstOrNull() ?: spec.rates.first()),
    )
    private var selectedPin = 1
    private var alternate = 0
    private var captureAlternate = 0
    private var configured = 0
    private var clockSetAt = System.nanoTime()
    private var recordings = mutableListOf<DacRecording>()
    private var framesReceived = 0L
    private var level = 0.0
    private var captureRemainder = 0.0
    private var feedbackCount = 0
    private var volume = 0
    private var lastPacketNs = 0L
    private var packetsSeen = 0
    private var mutedSince = false
    private var clockDropped = false
    private var rolandRate = 0
    private var rolandReadyAt = 0L

    /** Rate reads that would hang real firmware. */
    var hangingReads = 0
        private set
    /** Times the clock was programmed while audio was arriving. */
    var clockWritesWhilePlaying = 0
        private set

    @Volatile var onUnplug: (() -> Unit)? = null
    @Volatile var frozen = false
        private set

    /** Set once playback under test starts, so silent probes do not trip frame-counted faults. */
    @Volatile private var armed = false

    fun clearRecordings() = synchronized(lock) {
        recordings = mutableListOf()
        clockWritesWhilePlaying = 0
    }

    /** Forgets what was played so far, without the host selecting anything again. */
    fun restartRecording() = synchronized(lock) {
        val current = recordings.lastOrNull() ?: return
        recordings = mutableListOf(DacRecording(current.alternate, current.rateHz))
        level = 0.0
    }

    private fun idle(): Boolean = lastPacketNs != 0L && System.nanoTime() - lastPacketNs > IDLE_NS

    fun armFaults() = synchronized(lock) {
        framesReceived = 0
        armed = true
    }

    fun recordings(): List<DacRecording> = synchronized(lock) { recordings.filter { it.size > 0 } }

    fun currentRate(): Int = synchronized(lock) { rate() }

    private fun rate(): Int = clockRates.getValue(if (spec.dualCrystal && selectedPin == 2) DacSpec.CLOCK_B else DacSpec.CLOCK_A)

    private fun actualRate(): Double = rate() * (1.0 + spec.driftPpm / 1e6)

    fun clockChoices(id: Int): List<Int> = when {
        !spec.dualCrystal -> spec.rates
        id == DacSpec.CLOCK_A -> spec.rates.filter(::is44Family)
        else -> spec.rates.filterNot(::is44Family)
    }

    fun control(setup: ByteArray, data: ByteArray): Reply = synchronized(lock) {
        val type = setup.u8(0)
        val request = setup.u8(1)
        val value = setup.u8(2) or (setup.u8(3) shl 8)
        val index = setup.u8(4) or (setup.u8(5) shl 8)
        val length = setup.u8(6) or (setup.u8(7) shl 8)
        val answer = when (type and 0x60) {
            0 -> standard(type, request, value, index)
            0x40 -> vendorRequest((type and 0x80) != 0, request, value, data)
            else -> audioClass(type, request, value, index, data)
        }
        val delay = if ((type and 0x60) != 0) (spec.fault as? DacFault.SlowControl)?.milliseconds ?: 0 else 0
        Reply(answer?.let { if (it.size > length) it.copyOf(length) else it }, delay)
    }

    private fun standard(type: Int, request: Int, value: Int, index: Int): ByteArray? = when (request) {
        GET_STATUS -> ByteArray(2)
        CLEAR_FEATURE, SET_FEATURE -> EMPTY
        GET_DESCRIPTOR -> when (value shr 8) {
            0x01 -> descriptors.device
            0x02 -> descriptors.configuration
            0x03 -> descriptors.string(value and 0xff)
            else -> null
        }
        GET_CONFIGURATION -> DacDescriptors.bytes(configured)
        SET_CONFIGURATION -> EMPTY.also { configured = value and 0xff }
        GET_INTERFACE -> DacDescriptors.bytes(if (index == spec.streamingInterface) alternate else if (index == spec.captureInterface) captureAlternate else 0)
        SET_INTERFACE -> if ((type and 0x1f) == 1) selectAlternate(index, value) else null
        else -> null
    }

    private fun selectAlternate(interfaceNumber: Int, number: Int): ByteArray? {
        if (interfaceNumber != spec.streamingInterface && interfaceNumber != spec.captureInterface) return if (number == 0) EMPTY else null
        val chosen = spec.alternates.firstOrNull { it.number == number }
        if (number != 0 && chosen == null) return null
        if (interfaceNumber == spec.captureInterface && spec.sync == DacSync.ASYNC_IMPLICIT) {
            captureAlternate = number
            if (interfaceNumber != spec.streamingInterface) return EMPTY
        }
        if (interfaceNumber != spec.streamingInterface) return null
        if (number != 0 && number == (spec.fault as? DacFault.StalledAlternate)?.number) return null
        alternate = number
        level = 0.0
        if (chosen != null) {
            when (spec.vendor?.rateCommand) {
                RateCommand.NONE -> clockRates[DacSpec.CLOCK_A] = chosen.onlyRates?.single() ?: spec.rates.single()
                RateCommand.ROLAND, RateCommand.CLOCK -> Unit
                else -> if (!spec.uac2) clockRates[DacSpec.CLOCK_A] = spec.rates.last()
            }
            val resumed = spec.mutesAfterStop && armed && idle() && recordings.lastOrNull()?.alternate == chosen
            if (!resumed) recordings += DacRecording(chosen, rate())
            mutedSince = false
            lastPacketNs = 0
        }
        return EMPTY
    }

    private fun audioClass(type: Int, request: Int, value: Int, index: Int, data: ByteArray): ByteArray? {
        val input = (type and 0x80) != 0
        val selector = value shr 8
        if ((type and 0x1f) == 2) {
            val expected = when (spec.vendor?.rateCommand) {
                null, RateCommand.ENDPOINT -> spec.playbackEndpoint
                RateCommand.CAPTURE_ENDPOINT -> spec.captureEndpoint
                else -> return null
            }
            if (spec.vendor != null && index != expected) return null
            return if (spec.uac2 || selector != 1) null else endpointRate(input, request, data)
        }
        spec.vendor?.let { vendor ->
            return if (vendor.rateCommand == RateCommand.CLOCK && index shr 8 == vendor.clockId) {
                clockSource(DacSpec.CLOCK_A, input, request, selector, data)
            } else {
                null
            }
        }
        val entity = index shr 8
        return when (entity) {
            DacSpec.CLOCK_A, DacSpec.CLOCK_B -> if (spec.uac2) clockSource(entity, input, request, selector, data) else null
            DacSpec.CLOCK_SELECTOR -> when {
                !spec.uac2 || !spec.dualCrystal || selector != 1 || request != CUR -> null
                input -> DacDescriptors.bytes(selectedPin)
                data.isNotEmpty() && data.u8(0) in 1..2 -> EMPTY.also {
                    selectedPin = data.u8(0)
                    clockSetAt = System.nanoTime()
                }
                else -> null
            }
            DacSpec.FEATURE_UNIT -> feature(input, request, selector, data)
            else -> null
        }
    }

    /** Roland's rate request; the clock takes a moment and reports the old rate until then. */
    private fun vendorRequest(input: Boolean, request: Int, value: Int, data: ByteArray): ByteArray? {
        if (spec.vendor?.rateCommand != RateCommand.ROLAND || request != 3) return null
        if (rolandRate != 0 && System.nanoTime() >= rolandReadyAt) {
            setRate(DacSpec.CLOCK_A, rolandRate)
            rolandRate = 0
        }
        if (input) return if (value == 1) littleEndian(rate(), 4) else null
        val wanted = if (data.size == 4 && value == 8 && data.u8(0) == 0x40) readLittleEndian(data.copyOfRange(1, 4), 3) else 0
        if (wanted !in spec.rates) return null
        rolandRate = wanted
        rolandReadyAt = System.nanoTime() + ROLAND_SWITCH_NS
        return EMPTY
    }

    private fun endpointRate(input: Boolean, request: Int, data: ByteArray): ByteArray? {
        if (input) {
            if (spec.hangsOnRateRead || spec.vendor?.rateCommand == RateCommand.CAPTURE_ENDPOINT) hangingReads++
            if (request != UAC1_GET_CUR || spec.fault == DacFault.StalledRateReadback) return null
            return littleEndian(reportedRate(rate()), 3)
        }
        if (request != CUR || data.size < 3) return null
        return setRate(DacSpec.CLOCK_A, readLittleEndian(data, 3))
    }

    private fun clockSource(id: Int, input: Boolean, request: Int, selector: Int, data: ByteArray): ByteArray? {
        if (id == DacSpec.CLOCK_B && !spec.dualCrystal) return null
        return when {
            selector == 2 && input && request == CUR -> DacDescriptors.bytes(if (clockValid()) 1 else 0)
            selector != 1 -> null
            input && request == RANGE -> if (spec.fault == DacFault.StalledRateRange) null else rateRanges(id)
            input && request == CUR ->
                if (spec.fault == DacFault.StalledRateReadback) null else littleEndian(reportedRate(clockRates.getValue(id)), 4)
            !input && request == CUR && data.size >= 4 && !spec.fixedClock -> setRate(id, readLittleEndian(data, 4))
            else -> null
        }
    }

    private fun reportedRate(actual: Int): Int = if (spec.fault == DacFault.WrongRateReadback) 12_345 else actual

    private fun setRate(id: Int, rate: Int): ByteArray? {
        if (rate !in clockChoices(id)) return null
        if (armed && alternate != 0 && !idle() && lastPacketNs != 0L) clockWritesWhilePlaying++
        clockRates[id] = if (spec.swapsRates) swapped(rate).takeIf { it in clockChoices(id) } ?: rate else rate
        clockSetAt = System.nanoTime()
        return EMPTY
    }

    private fun clockValid(): Boolean = when (val fault = spec.fault) {
        DacFault.ClockNeverValid -> false
        is DacFault.ClockSettles -> System.nanoTime() - clockSetAt >= fault.milliseconds * 1_000_000L
        else -> true
    }

    private fun rateRanges(id: Int): ByteArray {
        val choices = clockChoices(id)
        if (spec.continuousRates) {
            return littleEndian(1, 2) + littleEndian(choices.min(), 4) + littleEndian(choices.max(), 4) + littleEndian(1, 4)
        }
        return choices.fold(littleEndian(choices.size, 2)) { out, rate ->
            out + littleEndian(rate, 4) + littleEndian(rate, 4) + littleEndian(0, 4)
        }
    }

    private fun feature(input: Boolean, request: Int, selector: Int, data: ByteArray): ByteArray? {
        if (selector !in 1..2) return null
        if (!input) {
            if (selector == 2 && data.size >= 2) volume = readLittleEndian(data, 2)
            return EMPTY
        }
        if (selector == 1) return ByteArray(1)
        return if (spec.uac2) {
            if (request == RANGE) {
                littleEndian(1, 2) + littleEndian(MIN_VOLUME, 2) + littleEndian(0, 2) + littleEndian(256, 2)
            } else {
                littleEndian(volume, 2)
            }
        } else {
            when (request) {
                UAC1_GET_CUR -> littleEndian(volume, 2)
                0x82 -> littleEndian(MIN_VOLUME, 2)
                0x83 -> littleEndian(0, 2)
                0x84 -> littleEndian(256, 2)
                else -> null
            }
        }
    }

    fun playbackPacket(source: ByteArray, offset: Int, length: Int) {
        var unplug = false
        synchronized(lock) {
            val recording = recordings.lastOrNull() ?: return
            if (alternate == 0) return
            val prefix = if (spec.lengthPrefix) 4 else 0
            val payload = length - prefix
            val frameBytes = spec.channelsOf(recording.alternate) * recording.alternate.subslotBytes
            if (!spec.runs(recording.alternate, rate())) recording.wrongClockPackets++
            val prefixWrong = prefix > 0 && (payload < 0 || readLittleEndian(source.copyOfRange(offset, offset + 4), 4) != payload)
            if (payload < 0 || payload % frameBytes != 0 || prefixWrong) {
                recording.malformedPackets++
                return
            }
            if (spec.mutesAfterStop && idle()) mutedSince = true
            lastPacketNs = System.nanoTime()
            if (mutedSince) {
                recording.mutedPackets++
                return
            }
            if (length > spec.packetPayload(recording.alternate)) recording.oversizedPackets++
            recording.append(source, offset + prefix, payload)
            val frames = payload / frameBytes
            level += frames - actualRate() / spec.intervalsPerSecond
            recording.level(level)
            if (!armed) return
            framesReceived += frames
            when (val fault = spec.fault) {
                is DacFault.Unplugged -> unplug = framesReceived >= fault.afterFrames
                is DacFault.ClockDrops -> if (!clockDropped && framesReceived >= fault.afterFrames) {
                    clockDropped = true
                    clockRates[DacSpec.CLOCK_A] = clockChoices(DacSpec.CLOCK_A).first { it != rate() }
                }
                is DacFault.Frozen -> if (framesReceived >= fault.afterFrames) frozen = true
                else -> Unit
            }
        }
        if (unplug) onUnplug?.invoke()
    }

    /** Whether the bus reports this playback packet as lost. */
    fun losesPacket(): Boolean = synchronized(lock) {
        val fault = spec.fault as? DacFault.LostPackets ?: return false
        packetsSeen++ % fault.every == 0
    }

    fun noteHostGap() = synchronized(lock) {
        recordings.lastOrNull()?.let { it.hostGaps++ }
        Unit
    }

    fun feedbackPacket(): ByteArray = synchronized(lock) {
        val perMicroframe = actualRate() / if (spec.highSpeed) 8_000 else 1_000
        when (spec.fault) {
            DacFault.EmptyFeedback -> EMPTY
            DacFault.GarbageFeedback -> ByteArray(if (spec.highSpeed || spec.uac2) 4 else 3) { if (feedbackCount % 2 == 0) 0 else -1 }
            DacFault.BogusFirstFeedback -> {
                val real = perMicroframe * if (spec.highSpeed) 65_536 else 16_384
                littleEndian(Math.round(if (feedbackCount < 4) real * 2 else real).toInt(), if (spec.highSpeed) 4 else 3)
            }
            DacFault.FeedbackInFullSpeedLayout -> littleEndian(Math.round(perMicroframe * (1 shl 14)).toInt(), 4)
            else -> if (spec.highSpeed) {
                littleEndian(Math.round(perMicroframe * (1 shl 16)).toInt(), 4)
            } else {
                littleEndian(Math.round(perMicroframe * (1 shl 14)).toInt(), 3)
            }
        }.also { feedbackCount++ }
    }

    /** Capture data on the playback clock: the packet sizes are what implicit feedback reads. */
    fun capturePacketBytes(): Int = synchronized(lock) {
        val chosen = spec.alternates.firstOrNull { it.number == captureAlternate } ?: return 0
        captureRemainder += actualRate() / spec.intervalsPerSecond
        val frames = captureRemainder.toInt()
        captureRemainder -= frames
        frames * (chosen.captureChannels ?: spec.channels) * chosen.subslotBytes
    }

    companion object {
        val EMPTY = ByteArray(0)
        const val GET_STATUS = 0x00
        const val CLEAR_FEATURE = 0x01
        const val SET_FEATURE = 0x03
        const val GET_DESCRIPTOR = 0x06
        const val GET_CONFIGURATION = 0x08
        const val SET_CONFIGURATION = 0x09
        const val GET_INTERFACE = 0x0A
        const val SET_INTERFACE = 0x0B
        const val CUR = 0x01
        const val RANGE = 0x02
        const val UAC1_GET_CUR = 0x81
        const val MIN_VOLUME = -12_800
        const val IDLE_NS = 100_000_000L
        const val ROLAND_SWITCH_NS = 80_000_000L

        fun swapped(rate: Int): Int = if (rate % 11_025 == 0) rate / 44_100 * 48_000 else rate / 48_000 * 44_100

        fun ByteArray.u8(index: Int): Int = this[index].toInt() and 0xff

        fun littleEndian(value: Int, bytes: Int) = ByteArray(bytes) { (value shr (it * 8)).toByte() }

        fun readLittleEndian(data: ByteArray, bytes: Int): Int =
            (0 until bytes).fold(0) { value, index -> value or (data.u8(index) shl (index * 8)) }
    }
}

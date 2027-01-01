package com.tanos.inami.externalaudio.lab

import com.tanos.inami.externalaudio.UsbPcmEncoding
import com.tanos.inami.externalaudio.UsbPcmRequest
import com.tanos.inami.model.UsbBufferProfile
import kotlin.random.Random

internal enum class Scenario {
    STEADY, PAUSE_RESUME, SEEK, NEXT_SONG,
    /** A pause long enough for the engine to stop its transfers, with keeping the connection switched off. */
    PAUSE_STOP,
    /** Play, pause, seek, volume and stop in random order and speed, then a song that must be perfect. */
    ABUSE,
}

internal data class LabCase(
    val seed: Int,
    val spec: DacSpec,
    val scenario: Scenario,
    val tracks: List<UsbPcmRequest>,
    val buffer: UsbBufferProfile,
)

/** Turns a seed into a DAC and something to play on it. The same seed always gives the same case. */
internal object DacGenerator {
    private class Identity(val vendorId: Int, val productId: Int)

    /** VID:PIDs that switch on one Inami quirk each, without changing which alternate settings carry PCM. */
    private val quirky = listOf(
        Identity(0x0c45, 0x6340), // no rate readback
        Identity(0x2fc6, 0xf06b), // 20 ms control delay
        Identity(0x054c, 0x0b8c), // interface before clock
        Identity(0x0a73, 0x003a), // always set the rate
        Identity(0x0525, 0xa4ad), // keep the interface on a rate change
        Identity(0x1686, 0x00dd), // length prefix on every packet
    )

    private val highSpeedRates = listOf(
        listOf(44_100, 48_000, 88_200, 96_000),
        listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000),
        listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000),
        listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000, 705_600, 768_000),
        listOf(48_000, 96_000, 192_000),
        listOf(48_000),
    )
    private val fullSpeedRates = listOf(
        listOf(44_100, 48_000),
        listOf(44_100, 48_000, 96_000),
        listOf(44_100, 48_000, 88_200, 96_000),
        listOf(48_000),
    )
    private val sourceRates = listOf(44_100, 44_100, 48_000, 48_000, 88_200, 96_000, 176_400, 192_000)

    /** VID:PIDs whose firmware fault the fake DAC copies, so Inami must recognise them. */
    private val faulty = listOf(
        Identity(0x001f, 0x0b21), // silent after a stop until the interface is selected again
        Identity(0x3703, 0x2000), // swaps the 44.1 and 48 kHz families
        Identity(0x0c45, 0x6340), // hangs when asked for its rate
    )

    /** Seeds above this copy firmware faults known from Linux and use the player roughly. */
    const val FAULT_SEEDS = 200_000

    /** Seeds above this play mono and surround on DACs with one to twenty outputs. */
    const val SURROUND_SEEDS = 100_000

    /** Seeds above this play on interfaces that speak their maker's own protocol, every known kind in turn. */
    const val VENDOR_SEEDS = 300_000

    fun case(seed: Int): LabCase = when {
        seed > VENDOR_SEEDS -> vendor(seed)
        seed > FAULT_SEEDS -> faults(seed)
        seed > SURROUND_SEEDS -> surround(seed)
        else -> stereo(seed)
    }

    private fun faults(seed: Int): LabCase {
        val random = Random(seed)
        var spec = generateSequence { dac(random) }
            .first { it.vendorId == 0x1209 && it.fault !is DacFault.Unplugged && it.fault !is DacFault.Frozen && it.fault != DacFault.ClockNeverValid }
        if (random.nextInt(2) == 0) {
            val identity = faulty.random(random)
            spec = spec.copy(vendorId = identity.vendorId, productId = identity.productId)
            // A DAC that swaps its families has one clock and runs both of them.
            if (spec.swapsRates) {
                val rates = spec.rates.filter { it <= 192_000 }.flatMap { listOf(it, FakeDac.swapped(it)) }.distinct().sorted()
                spec = spec.copy(dualCrystal = false, fault = null, rates = rates)
            }
        }
        val pcm = spec.alternates.filter { it.kind == AlternateKind.PCM }
        val low = spec.rates.filter { it <= 48_000 }
        if (pcm.size > 1 && low.isNotEmpty() && low.size < spec.rates.size && spec.fault !is DacFault.StalledAlternate && random.nextBoolean()) {
            val deepest = pcm.maxBy { it.bits }
            spec = spec.copy(alternates = spec.alternates.map { if (it == deepest) it.copy(maximumRate = 48_000) else it })
        }
        val contiguous = spec.uac2 && !spec.dualCrystal && spec.rates.size > 1 && is44Family(spec.rates.first()) && (96_000 !in spec.rates || 88_200 in spec.rates) && !spec.swapsRates
        spec = spec.copy(continuousRates = contiguous && random.nextInt(3) == 0)
        val choices = buildList {
            add(spec.fault)
            add(DacFault.LostPackets(random.nextInt(20, 200)))
            if (spec.sync == DacSync.ASYNC_EXPLICIT) repeat(2) { add(DacFault.BogusFirstFeedback) }
            if (spec.uac2 && spec.vendorId != 0x0c45 && !spec.fixedClock && !spec.swapsRates && !spec.dualCrystal) add(DacFault.ClockDrops(random.nextInt(4_000, 8_000)))
        }
        spec = spec.copy(fault = choices.random(random))
        val scenario = if (spec.fault is DacFault.ClockDrops) Scenario.STEADY else
            listOf(Scenario.PAUSE_STOP, Scenario.PAUSE_STOP, Scenario.ABUSE, Scenario.ABUSE, Scenario.STEADY, Scenario.NEXT_SONG).random(random)
        val tracks = List(if (scenario == Scenario.NEXT_SONG) 3 else 1) { request(random, spec).copy(dop = false) }
        return LabCase(seed, spec, scenario, tracks, UsbBufferProfile.entries.random(random))
    }

    private fun vendor(seed: Int): LabCase {
        val random = Random(seed)
        val dac = VendorProfile.all[(seed - VENDOR_SEEDS - 1) % VendorProfile.all.size]
        val drift = if (dac.sync == DacSync.ASYNC_IMPLICIT) listOf(0, 100, -1_000, 1_000, 3_000, -3_000).random(random) else 0
        val spec = dac.copy(driftPpm = drift)
        val scenario = listOf(Scenario.STEADY, Scenario.PAUSE_RESUME, Scenario.SEEK, Scenario.NEXT_SONG, Scenario.PAUSE_STOP, Scenario.ABUSE).random(random)
        val native = (spec.rates + sourceRates).random(random)
        val tracks = List(if (scenario == Scenario.NEXT_SONG) 3 else 1) {
            UsbPcmRequest(if (it == 0) native else sourceRates.random(random), 2, UsbPcmEncoding.entries.random(random))
        }
        return LabCase(seed, spec, scenario, tracks, UsbBufferProfile.entries.random(random))
    }

    private fun surround(seed: Int): LabCase {
        val random = Random(seed)
        val base = generateSequence { dac(random) }.first { it.highSpeed && it.fault !is DacFault.Unplugged && it.fault !is DacFault.Frozen }
        val outputs = listOf(1, 2, 2, 2, 4, 6, 8, 10, 20).random(random)
        val wide = base.copy(channels = outputs, interval = if (outputs > 2) 1 else base.interval)
        val spec = wide.copy(rates = wide.rates.filter(wide::fitsBus).ifEmpty { listOf(48_000) })
            .let { if (it.rates.any(::is44Family) && !it.rates.all(::is44Family)) it else it.copy(dualCrystal = false) }
            .let { if (it.fixedClock || 48_000 !in it.rates) it.copy(fault = null) else it }
        val rates = if (spec.fault == DacFault.StalledRateRange) spec.rates.filter { it <= 192_000 } else sourceRates
        val track = UsbPcmRequest(rates.random(random), if (outputs == 1) 1 else random.nextInt(1, 9), UsbPcmEncoding.entries.random(random))
        return LabCase(seed, spec, Scenario.STEADY, listOf(track), UsbBufferProfile.entries.random(random))
    }

    private fun stereo(seed: Int): LabCase {
        val random = Random(seed)
        val spec = dac(random)
        val frameLimited = spec.fault is DacFault.Unplugged || spec.fault is DacFault.Frozen
        val scenario = if (frameLimited) Scenario.STEADY else Scenario.entries.random(random)
        val tracks = List(if (scenario == Scenario.NEXT_SONG) 3 else 1) { request(random, spec) }
        return LabCase(seed, spec, scenario, tracks, UsbBufferProfile.entries.random(random))
    }

    private fun request(random: Random, spec: DacSpec): UsbPcmRequest {
        val dopPossible = 176_400 in spec.rates && spec.usablePcm.any { it.bits >= 24 } &&
            spec.fault == null && spec.channels == 2
        if (dopPossible && random.nextInt(5) == 0) return UsbPcmRequest(176_400, 2, UsbPcmEncoding.PCM_24, dop = true)
        // Without readable ranges no player can know which rates to avoid.
        val rates = if (spec.fault == DacFault.StalledRateRange) spec.rates.filter { it <= 192_000 } else sourceRates
        return UsbPcmRequest(rates.random(random), spec.channels, UsbPcmEncoding.entries.random(random))
    }

    private fun dac(random: Random): DacSpec {
        val highSpeed = random.nextInt(4) != 0
        val uac2 = highSpeed || random.nextInt(3) == 0
        val sync = when {
            uac2 -> listOf(
                DacSync.ASYNC_EXPLICIT, DacSync.ASYNC_EXPLICIT, DacSync.ASYNC_EXPLICIT,
                DacSync.ASYNC_IMPLICIT, DacSync.ADAPTIVE, DacSync.SYNCHRONOUS,
            ).random(random)
            else -> listOf(DacSync.ADAPTIVE, DacSync.ASYNC_EXPLICIT, DacSync.SYNCHRONOUS).random(random)
        }
        val identity = if (uac2 && random.nextInt(4) == 0) quirky.random(random) else Identity(0x1209, 0x1000 + random.nextInt(0x1000))
        val base = DacSpec(
            vendorId = identity.vendorId,
            productId = identity.productId,
            highSpeed = highSpeed,
            uac2 = uac2,
            sync = sync,
            interval = if (highSpeed) listOf(1, 1, 1, 2, 3, 4).random(random) else 1,
            channels = 2,
            alternates = alternates(random, uac2, highSpeed),
            rates = emptyList(),
            dualCrystal = false,
            driftPpm = 0,
            fault = null,
        )
        val rates = (if (highSpeed) highSpeedRates else fullSpeedRates).random(random).filter(base::fitsBus)
        val dual = uac2 && rates.any(::is44Family) && !rates.all(::is44Family) && random.nextInt(3) == 0
        val asynchronous = sync == DacSync.ASYNC_EXPLICIT || sync == DacSync.ASYNC_IMPLICIT
        val spec = base.copy(
            rates = rates,
            dualCrystal = dual,
            driftPpm = if (asynchronous) listOf(0, 100, -100, 1_000, -1_000, 3_000, -3_000).random(random) else 0,
        )
        if (random.nextInt(2) == 0) return spec
        return spec.copy(fault = faults(random, spec).random(random))
    }

    private fun alternates(random: Random, uac2: Boolean, highSpeed: Boolean): List<DacAlternate> {
        val layouts = listOf(
            listOf(2 to 16),
            listOf(3 to 24),
            listOf(2 to 16, 3 to 24),
            listOf(4 to 24, 2 to 16),
            listOf(4 to 32, 2 to 16),
            listOf(2 to 16, 3 to 24, 4 to 32),
        )
        val pcm = (if (uac2) layouts else layouts.take(3)).random(random)
            .mapIndexed { index, (bytes, bits) -> DacAlternate(index + 1, bytes, bits) }
        if (!highSpeed) return pcm
        return when (random.nextInt(5)) {
            0 -> pcm + DacAlternate(pcm.size + 1, 4, 32, AlternateKind.RAW_DSD)
            1 -> pcm + DacAlternate(pcm.size + 1, 4, 32, AlternateKind.IEEE_FLOAT)
            else -> pcm
        }
    }

    private fun faults(random: Random, spec: DacSpec): List<DacFault> = buildList {
        val neutral = spec.vendorId == 0x1209
        add(DacFault.WrongRateReadback)
        add(DacFault.StalledRateReadback)
        add(DacFault.SlowControl(random.nextInt(5, 40)))
        add(DacFault.Unplugged(random.nextInt(2_000, 12_000)))
        add(DacFault.Frozen(random.nextInt(2_000, 12_000)))
        if (spec.uac2 && neutral) {
            add(DacFault.ClockSettles(random.nextInt(50, 400)))
            if (!spec.fixedClock) add(DacFault.ClockNeverValid)
            if (!spec.fixedClock && 48_000 in spec.rates) add(DacFault.StalledRateRange)
        }
        if (spec.usablePcm.size > 1) add(DacFault.StalledAlternate(spec.usablePcm.random(random).number))
        if (spec.sync == DacSync.ASYNC_EXPLICIT) {
            add(DacFault.GarbageFeedback)
            add(DacFault.EmptyFeedback)
            if (spec.highSpeed) add(DacFault.FeedbackInFullSpeedLayout)
        }
    }
}

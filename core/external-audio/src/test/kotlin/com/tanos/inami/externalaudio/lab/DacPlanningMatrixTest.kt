package com.tanos.inami.externalaudio.lab

import com.tanos.inami.externalaudio.UsbAlternateProbe
import com.tanos.inami.externalaudio.UsbAudioCapabilities
import com.tanos.inami.externalaudio.UsbAudioDescriptorParser
import com.tanos.inami.externalaudio.UsbAudioNativeBridge
import com.tanos.inami.externalaudio.UsbOutputPlanner
import org.junit.Assert.assertTrue
import org.junit.Test

/** The parser and planner over thousands of generated DACs. Needs no USB, so it runs on any PC. */
class DacPlanningMatrixTest {
    @Test
    fun everyGeneratedDacIsReadAndPlannedCorrectly() {
        val failures = mutableListOf<String>()
        for (seed in (1..CASES) + (1..CASES / 4).flatMap { listOf(DacGenerator.SURROUND_SEEDS + it, DacGenerator.FAULT_SEEDS + it, DacGenerator.VENDOR_SEEDS + it) }) {
            val case = DacGenerator.case(seed)
            val dac = FakeDac(case.spec)
            val problems = UsbAudioDescriptorParser.parse(dac.descriptors.raw, 1).fold(
                onSuccess = { parsed ->
                    val probed = probed(dac, parsed)
                    PlanOracle.descriptorProblems(case.spec, parsed) + case.tracks.flatMap { track ->
                        PlanOracle.planProblems(
                            case.spec,
                            track,
                            UsbOutputPlanner.plan(probed, track, allowResampling = true, allowChannelMixing = true),
                        )
                    }
                },
                onFailure = { listOf("parser refused the DAC: $it") },
            )
            if (problems.isNotEmpty()) failures += "seed $seed ${case.spec}\n  ${problems.joinToString("\n  ")}"
        }
        assertTrue("${failures.size} of $CASES failed\n${failures.take(10).joinToString("\n")}", failures.isEmpty())
    }

    /** What the silent probe would have learned from this DAC. */
    private fun probed(dac: FakeDac, parsed: UsbAudioCapabilities): UsbAudioCapabilities {
        val rates = parsed.clockSources.keys.associateWith { id ->
            val reply = dac.control(DacDescriptors.bytes(0xA1, 0x02, 0x00, 0x01, 0x00, id, 0xff, 0x00), ByteArray(0)).data
            UsbAudioNativeBridge.expandRanges(reply?.let(::ranges).orEmpty())
        }.filterValues { it.isNotEmpty() }
        val stalled = (dac.spec.fault as? DacFault.StalledAlternate)?.number
        return parsed.copy(
            clockSourceRates = rates,
            highSpeed = dac.spec.highSpeed,
            alternateProbes = parsed.formats.flatMap { format ->
                val code = if (format.alternateSetting == stalled) -32 else 0
                listOfNotNull(dac.spec.rates.firstOrNull(::is44Family), dac.spec.rates.firstOrNull { !is44Family(it) }).map { rate ->
                    val path = format.clockPaths.firstOrNull { rate in dac.clockChoices(it.clockSourceId) }
                    UsbAlternateProbe(format.interfaceNumber, format.alternateSetting, rate, code, path)
                }
            },
        )
    }

    private fun ranges(reply: ByteArray): List<UsbAudioNativeBridge.ClockRange> {
        fun word(offset: Int) = (0 until 4).fold(0) { value, byte -> value or ((reply[offset + byte].toInt() and 0xff) shl (byte * 8)) }
        return (0 until (reply.size - 2) / 12).map { index ->
            val base = 2 + index * 12
            UsbAudioNativeBridge.ClockRange(word(base), word(base + 4), word(base + 8))
        }
    }

    private companion object {
        const val CASES = 20_000
    }
}

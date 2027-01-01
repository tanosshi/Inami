package com.tanos.inami.externalaudio.lab

import com.tanos.inami.externalaudio.UsbAudioCapabilities
import com.tanos.inami.externalaudio.UsbOutputPlan
import com.tanos.inami.externalaudio.UsbPcmRequest

/** Judges the parser and planner against what the DAC really is, not against what the parser believed. */
internal object PlanOracle {
    fun descriptorProblems(spec: DacSpec, capabilities: UsbAudioCapabilities): List<String> = buildList {
        val expected = spec.alternates.filter { it.kind == AlternateKind.PCM }.associateBy(DacAlternate::number)
        val parsed = capabilities.formats.associateBy { it.alternateSetting }
        if (parsed.keys != expected.keys) add("parser offers alternates ${parsed.keys.sorted()}, DAC has PCM on ${expected.keys.sorted()}")
        for ((number, format) in parsed) {
            val alternate = expected[number] ?: continue
            if (format.subslotSizeBytes != alternate.subslotBytes || format.bitDepth != alternate.bits || format.channelCount != spec.channelsOf(alternate)) {
                add("alternate $number parsed as ${format.bitDepth} bits in ${format.subslotSizeBytes} bytes, ${format.channelCount} channels")
            }
            if (format.interfaceNumber != spec.streamingInterface || format.endpointAddress != spec.playbackEndpoint) add("alternate $number: wrong interface or endpoint")
            val explicit = format.feedbackEndpointAddress != null
            val implicit = format.implicitFeedback != null
            if (explicit != (spec.sync == DacSync.ASYNC_EXPLICIT)) add("alternate $number: explicit feedback found = $explicit for ${spec.sync}")
            if (implicit != (spec.sync == DacSync.ASYNC_IMPLICIT)) add("alternate $number: implicit feedback found = $implicit for ${spec.sync}")
        }
    }

    fun canBeExact(spec: DacSpec, request: UsbPcmRequest): Boolean =
        spec.usablePcm.any { it.bits >= request.encoding.significantBits && spec.runs(it, request.sampleRateHz) }

    fun planProblems(spec: DacSpec, request: UsbPcmRequest, plan: UsbOutputPlan?): List<String> = buildList {
        if (plan == null) {
            add("no plan for ${request.label}, DAC runs ${spec.rates}")
            return@buildList
        }
        val alternate = spec.usablePcm.firstOrNull { it.number == plan.format.alternateSetting }
        if (alternate == null) add("plan uses alternate ${plan.format.alternateSetting}, which cannot play PCM")
        if (plan.outputRateHz !in spec.rates) add("plan runs ${plan.outputRateHz} Hz, DAC runs ${spec.rates}")
        if (alternate != null && !spec.runs(alternate, plan.outputRateHz)) add("plan runs ${plan.outputRateHz} Hz on alternate ${alternate.number}, which cannot")
        if (spec.usablePcm.any { spec.runs(it, request.sampleRateHz) } && plan.resampling) add("resamples ${request.sampleRateHz} Hz although the DAC runs it")
        if (canBeExact(spec, request) && alternate != null && alternate.bits < request.encoding.significantBits) {
            add("picks ${alternate.bits} bits for ${request.encoding.label} although a deeper alternate works")
        }
        if (spec.dualCrystal) {
            val clock = if (is44Family(plan.outputRateHz)) DacSpec.CLOCK_A else DacSpec.CLOCK_B
            if (plan.clockPath?.clockSourceId != clock) add("routes ${plan.outputRateHz} Hz to clock ${plan.clockPath?.clockSourceId}")
        }
    }
}

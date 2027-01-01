package com.tanos.inami.externalaudio

/**
 * Chooses the alternate setting, hardware rate and clock source for a stream. Native delivery at the
 * source rate always wins (bit-perfect); resampling is only planned when the DAC's clocks cannot run
 * that rate, preferring an integer multiple in the same 44.1/48 kHz family.
 */
object UsbOutputPlanner {
    val STANDARD_RATES_HZ = listOf(
        32_000, 44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000, 705_600, 768_000,
    )

    fun plan(
        capabilities: UsbAudioCapabilities,
        request: UsbPcmRequest,
        targetRateHz: Int = request.sampleRateHz,
        allowResampling: Boolean,
        maxRateHz: Int? = null,
        allowChannelMixing: Boolean = false,
    ): UsbOutputPlan? {
        if (request.channelCount !in 1..8 || request.sampleRateHz <= 0 || targetRateHz <= 0) return null
        val eligible = capabilities.formats.filter { !request.dop || it.bitDepth >= 24 }
        val target = Target(capabilities, request, targetRateHz, allowResampling, maxRateHz)
        val matching = eligible.filter { it.channelCount == request.channelCount }
        // DoP must never be mixed.
        if (!allowChannelMixing || request.dop) return planOn(target, matching)
        nativePlan(target, rankFormats(matching, request))?.let { return it }
        val byWidth = eligible.filter { it.channelCount >= 2 && it.channelCount != request.channelCount }
            .groupBy { it.channelCount }
            .toSortedMap()
            .values
        // Stereo stays untouched on the first pair of a wider layout, so that beats resampling in a matching one.
        if (request.channelCount <= 2) byWidth.firstNotNullOfOrNull { nativePlan(target, rankFormats(it, request)) }?.let { return it }
        planOn(target, matching)?.let { return it }
        // Without a matching layout that works, surround and mono are mixed to the DAC's stereo output, or to the first
        // pair of an audio interface that only has wider ones.
        // Interfaces give up channels at high rates, so the narrowest layout may not run the song's own rate.
        return byWidth.firstNotNullOfOrNull { nativePlan(target, rankFormats(it, request)) }
            ?: byWidth.firstNotNullOfOrNull { planOn(target, it) }
    }

    private class Target(
        val capabilities: UsbAudioCapabilities,
        val request: UsbPcmRequest,
        val rateHz: Int,
        val allowResampling: Boolean,
        val maxRateHz: Int?,
    ) {
        fun allows(rateHz: Int): Boolean = maxRateHz == null || rateHz <= maxRateHz

        fun planFor(format: UsbAudioFormat, outputRateHz: Int) = UsbOutputPlan(
            format,
            request.sampleRateHz,
            outputRateHz,
            clockPathFor(capabilities, format, outputRateHz),
            request.channelCount,
        )
    }

    private fun nativePlan(target: Target, candidates: List<UsbAudioFormat>): UsbOutputPlan? {
        if (!target.allows(target.rateHz)) return null
        return candidates.firstOrNull { runsNatively(target.capabilities, it, target.rateHz) }
            ?.let { target.planFor(it, target.rateHz) }
    }

    private fun planOn(target: Target, formats: List<UsbAudioFormat>): UsbOutputPlan? {
        val candidates = rankFormats(formats, target.request)
        nativePlan(target, candidates)?.let { return it }
        if (!target.allowResampling || target.request.dop) return null
        return candidates.firstNotNullOfOrNull { format ->
            val rates = supportedRates(target.capabilities, format)
                ?.filter { target.allows(it) && runsNatively(target.capabilities, format, it) }
                .orEmpty()
            bestResampleRate(target.rateHz, rates)?.let { target.planFor(format, it) }
        }
    }

    fun runsNatively(capabilities: UsbAudioCapabilities, format: UsbAudioFormat, rateHz: Int): Boolean {
        val rates = supportedRates(capabilities, format)
        return fitsPacket(capabilities, format, rateHz) &&
            (rates == null || rateHz in rates) &&
            capabilities.probeAllows(format, rateHz)
    }

    fun nativeBitDepth(capabilities: UsbAudioCapabilities, channelCount: Int, rateHz: Int): Int? =
        capabilities.formats
            .filter { it.channelCount == channelCount && runsNatively(capabilities, it, rateHz) }
            .maxOfOrNull { it.bitDepth }

    /** Hardware rates for a format, or null when the descriptors do not say (native code verifies). */
    fun supportedRates(capabilities: UsbAudioCapabilities, format: UsbAudioFormat): Set<Int>? {
        if (format.sampleRatesHz.isNotEmpty()) return format.sampleRatesHz
        format.continuousRateRange?.let { range ->
            return STANDARD_RATES_HZ.filter { it in range }.toSet() + setOf(range.first, range.last)
        }
        val clocked = format.clockPaths.flatMap { capabilities.clockSourceRates[it.clockSourceId].orEmpty() }.toSet()
        val limits = format.alternateRatesHz ?: return clocked.ifEmpty { null }
        return if (clocked.isEmpty()) limits else clocked.intersect(limits).ifEmpty { clocked }
    }

    fun bestResampleRate(sourceRateHz: Int, rates: Collection<Int>): Int? {
        if (rates.isEmpty()) return null
        val family = if (sourceRateHz % 11_025 == 0) 11_025 else 8_000
        val sameFamily = rates.filter { it % family == 0 }
        return sameFamily.filter { it >= sourceRateHz }.minOrNull()
            ?: sameFamily.maxOrNull()
            ?: rates.filter { it >= sourceRateHz }.minOrNull()
            ?: rates.max()
    }

    private fun rankFormats(formats: List<UsbAudioFormat>, request: UsbPcmRequest): List<UsbAudioFormat> {
        val sourceBits = request.encoding.significantBits
        return if (request.encoding == UsbPcmEncoding.PCM_FLOAT) {
            // Float may carry processed audio with more than 24 bits of precision: use the deepest slot.
            formats.sortedWith(compareByDescending<UsbAudioFormat> { it.bitDepth }.thenBy { it.subslotSizeBytes })
        } else {
            formats.sortedWith(
                compareBy<UsbAudioFormat> { if (it.bitDepth >= sourceBits) 0 else 1 }
                    .thenBy { if (it.bitDepth >= sourceBits) it.bitDepth else -it.bitDepth }
                    .thenBy { it.subslotSizeBytes },
            )
        }
    }

    private fun clockPathFor(capabilities: UsbAudioCapabilities, format: UsbAudioFormat, rateHz: Int): UsbClockPath? =
        format.clockPaths.firstOrNull { rateHz in capabilities.clockSourceRates[it.clockSourceId].orEmpty() }
            ?: capabilities.probedClockPath(format, rateHz)
            ?: format.clockPaths.firstOrNull()

    /** For DACs that do not report their rates: the clock that ran this rate family during the silent probe. */
    private fun UsbAudioCapabilities.probedClockPath(format: UsbAudioFormat, rateHz: Int): UsbClockPath? =
        alternateProbes.firstOrNull {
            it.passed && it.clockPath in format.clockPaths &&
                it.interfaceNumber == format.interfaceNumber && it.alternateSetting == format.alternateSetting &&
                (it.sampleRateHz % 11_025 == 0) == (rateHz % 11_025 == 0)
        }?.clockPath

    /** Same packet arithmetic as the native engine (usb_packet_math.h), on the bus speed the probe saw. */
    fun fitsPacket(capabilities: UsbAudioCapabilities, format: UsbAudioFormat, rateHz: Int): Boolean =
        UsbPacketMath.fits(
            rateHz = rateHz,
            maximumPacketSize = format.maximumPacketSize,
            interval = format.interval,
            bytesPerFrame = format.bytesPerFrame,
            highSpeed = capabilities.highSpeed ?: true,
            lengthPrefix = (capabilities.quirkFlags and UsbAudioQuirks.TX_LENGTH_PREFIX) != 0,
        )
}

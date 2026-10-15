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
        val exact = eligible.filter { it.channelCount == request.channelCount }
        // Without a matching layout, surround and mono are mixed to the DAC's stereo output. DoP must never be mixed.
        val channels = if (exact.isEmpty() && allowChannelMixing && !request.dop) {
            eligible.filter { it.channelCount == 2 }
        } else {
            exact
        }
        val candidates = rankFormats(channels, request)
        if (candidates.isEmpty()) return null
        val withinCap = { rate: Int -> maxRateHz == null || rate <= maxRateHz }

        if (withinCap(targetRateHz)) {
            candidates.firstOrNull { runsNatively(capabilities, it, targetRateHz) }?.let { format ->
                return UsbOutputPlan(
                    format,
                    request.sampleRateHz,
                    targetRateHz,
                    clockPathFor(capabilities, format, targetRateHz),
                    request.channelCount,
                )
            }
        }

        if (!allowResampling || request.dop) return null
        for (format in candidates) {
            val rates = supportedRates(capabilities, format)
                ?.filter { withinCap(it) && runsNatively(capabilities, format, it) }
                .orEmpty()
            val rate = bestResampleRate(targetRateHz, rates) ?: continue
            return UsbOutputPlan(format, request.sampleRateHz, rate, clockPathFor(capabilities, format, rate), request.channelCount)
        }
        return null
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
        return clocked.ifEmpty { null }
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
            ?: format.clockPaths.firstOrNull()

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

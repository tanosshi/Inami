package com.tanos.inami.externalaudio

/**
 * Chooses the alternate setting, hardware rate and clock source for a stream. Native delivery at the
 * source rate always wins (bit-perfect); resampling is only planned when the DAC's clocks cannot run
 * that rate, preferring an integer multiple in the same 44.1/48 kHz family.
 */
internal object UsbOutputPlanner {
    val STANDARD_RATES_HZ = listOf(
        32_000, 44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000, 705_600, 768_000,
    )

    fun plan(
        capabilities: UsbAudioCapabilities,
        request: UsbPcmRequest,
        targetRateHz: Int = request.sampleRateHz,
        allowResampling: Boolean,
    ): UsbOutputPlan? {
        if (request.channelCount !in 1..8 || request.sampleRateHz <= 0 || targetRateHz <= 0) return null
        val candidates = rankFormats(
            capabilities.formats.filter { it.channelCount == request.channelCount && (!request.dop || it.bitDepth >= 24) },
            request,
        )
        if (candidates.isEmpty()) return null

        candidates.firstOrNull { format ->
            val rates = supportedRates(capabilities, format)
            fitsPacket(format, targetRateHz) && (rates == null || targetRateHz in rates)
        }?.let { format -> return UsbOutputPlan(format, request.sampleRateHz, targetRateHz, clockPathFor(capabilities, format, targetRateHz)) }

        if (!allowResampling || request.dop) return null
        for (format in candidates) {
            val rates = supportedRates(capabilities, format)?.filter { fitsPacket(format, it) }.orEmpty()
            val rate = bestResampleRate(targetRateHz, rates) ?: continue
            return UsbOutputPlan(format, request.sampleRateHz, rate, clockPathFor(capabilities, format, rate))
        }
        return null
    }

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

    private fun fitsPacket(format: UsbAudioFormat, rateHz: Int): Boolean {
        val payload = (format.maximumPacketSize and 0x7ff) * (1 + ((format.maximumPacketSize shr 11) and 0x3))
        val intervalsPerSecond = 8_000 shr (format.interval - 1).coerceIn(0, 7)
        // One spare frame lets asynchronous feedback run slightly above nominal.
        val framesPerPacket = (rateHz + intervalsPerSecond - 1) / intervalsPerSecond + 1
        return framesPerPacket * format.channelCount * format.subslotSizeBytes <= payload
    }
}

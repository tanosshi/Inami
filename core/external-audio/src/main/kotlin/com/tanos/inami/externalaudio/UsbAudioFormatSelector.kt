package com.tanos.inami.externalaudio

internal object UsbAudioFormatSelector {
    private val COMMON_SAMPLE_RATES_HZ = setOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000)

    fun select(
        capabilities: UsbAudioCapabilities,
        request: UsbPcmRequest,
    ): UsbAudioFormat? {
        if (request.channelCount != 2) return null
        if (request.sampleRateHz !in COMMON_SAMPLE_RATES_HZ) return null
        if (request.bytesPerSampleSlot !in 2..4) return null
        if (request.validBitsPerSample !in setOf(16, 24, 32)) return null

        return capabilities.formats
            .asSequence()
            .filter { it.channelCount == request.channelCount }
            .filter { it.subslotSizeBytes == request.bytesPerSampleSlot }
            .filter { it.bitDepth == request.validBitsPerSample }
            .filter {
                request.sampleRateHz in it.sampleRatesHz ||
                    (it.sampleRatesHz.isEmpty() &&
                        ((it.usbAudioClassVersion ?: 0) < 0x0200 || it.clockSourceId != null))
            }
            .filter { format ->
                val minimumFramesPerUsbUnit = (request.sampleRateHz + 7_999) / 8_000
                minimumFramesPerUsbUnit * request.channelCount * request.bytesPerSampleSlot <=
                    format.maximumPacketSize
            }
            .sortedWith(
                compareBy<UsbAudioFormat> { it.sampleRatesHz.isEmpty() }
                    .thenBy { it.alternateSetting },
            )
            .firstOrNull()
    }
}

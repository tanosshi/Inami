package com.tanos.inami.model

/** What [withHiFi] has to change, in the order a person would explain it. */
enum class HiFiChange { DIRECT_OUTPUT, BIT_PERFECT, FULL_LEVEL, SOURCE_RATE, NO_RATE_LIMIT, FULL_RESOLUTION }

/** Everything samples need to reach a DAC unchanged, and nothing that would stop them. Fixed volume may stay: it is full level too. */
fun ExternalAudioSettings.withHiFi(): ExternalAudioSettings = copy(
    mode = ExternalAudioMode.DIRECT_WHEN_AVAILABLE,
    bitPerfectEnabled = true,
    volumeMode = if (volumeMode == UsbVolumeMode.FIXED) volumeMode else UsbVolumeMode.AUTO,
    sampleRateMode = UsbSampleRateMode.FOLLOW_SOURCE,
    maxSampleRateHz = null,
    softwareDecoder = true,
)

val ExternalAudioSettings.isHiFi: Boolean get() = this == withHiFi()

val ExternalAudioSettings.hiFiChanges: List<HiFiChange>
    get() = buildList {
        val hiFi = withHiFi()
        if (mode != hiFi.mode) add(HiFiChange.DIRECT_OUTPUT)
        if (!bitPerfectEnabled) add(HiFiChange.BIT_PERFECT)
        if (volumeMode != hiFi.volumeMode) add(HiFiChange.FULL_LEVEL)
        if (sampleRateMode != hiFi.sampleRateMode) add(HiFiChange.SOURCE_RATE)
        if (maxSampleRateHz != null) add(HiFiChange.NO_RATE_LIMIT)
        if (!softwareDecoder) add(HiFiChange.FULL_RESOLUTION)
    }

/** Leaves Hi-Fi the way it was entered; without that memory only the parts that cost something go off again. */
fun ExternalAudioSettings.withoutHiFi(before: ExternalAudioSettings?): ExternalAudioSettings =
    if (before == null || before.isHiFi) {
        copy(bitPerfectEnabled = false)
    } else {
        copy(
            mode = before.mode,
            bitPerfectEnabled = before.bitPerfectEnabled,
            volumeMode = before.volumeMode,
            sampleRateMode = before.sampleRateMode,
            maxSampleRateHz = before.maxSampleRateHz,
            softwareDecoder = before.softwareDecoder,
        )
    }

package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class ExternalAudioMode {
    ANDROID_AUDIO,
    ASK_WHEN_CONNECTED,
    DIRECT_WHEN_AVAILABLE,
}

@Serializable
enum class ExternalAudioFailurePolicy {
    FALLBACK_TO_ANDROID,
    STOP_PLAYBACK,
}

@Serializable
enum class UnsupportedUsbFormatPolicy {
    FALLBACK_TO_ANDROID,
    CONVERT_TO_PCM,
    STOP_PLAYBACK,
}

@Serializable
enum class UsbBufferProfile {
    SAFE,
    BALANCED,
    LOW_LATENCY,
}

@Serializable
enum class UsbVolumeMode {
    AUTO,
    HARDWARE,
    SOFTWARE,
    FIXED,
}

@Serializable
enum class UsbOutputMethod {
    AUTOMATIC,
    INAMI_ENGINE,
    ANDROID_DRIVER,
}

@Serializable
enum class UsbSampleRateMode {
    FOLLOW_SOURCE,
    PREFERRED_RATE,
}

@Serializable
enum class UsbResamplerQuality {
    HIGH,
    VERY_HIGH,
}

@Serializable
enum class DsdPcmRate(val rateHz: Int) {
    RATE_88_2(88_200),
    RATE_176_4(176_400),
    RATE_352_8(352_800),
}

@Serializable
data class ExternalAudioSettings(
    val mode: ExternalAudioMode = ExternalAudioMode.ANDROID_AUDIO,
    val failurePolicy: ExternalAudioFailurePolicy = ExternalAudioFailurePolicy.FALLBACK_TO_ANDROID,
    val unsupportedFormatPolicy: UnsupportedUsbFormatPolicy = UnsupportedUsbFormatPolicy.FALLBACK_TO_ANDROID,
    val bitPerfectEnabled: Boolean = false,
    val sampleRateMode: UsbSampleRateMode = UsbSampleRateMode.FOLLOW_SOURCE,
    val preferredSampleRate: Int? = null,
    val bufferProfile: UsbBufferProfile = UsbBufferProfile.SAFE,
    val volumeMode: UsbVolumeMode = UsbVolumeMode.AUTO,
    val fixedOutputWarningAccepted: Boolean = false,
    val pauseOnDisconnect: Boolean = true,
    val resumeAfterReconnect: Boolean = false,
    val keepConnectionWhilePaused: Boolean = true,
    val preferredDeviceId: String? = null,
    /** USB DAC: decode with FFmpeg ahead of device codecs so lossless sources keep their full bit depth. */
    val softwareDecoder: Boolean = true,
    /** Resample with libsoxr when the DAC's clocks cannot run the source rate natively. */
    val resampleUnsupportedRates: Boolean = true,
    val resamplerQuality: UsbResamplerQuality = UsbResamplerQuality.VERY_HIGH,
    /** Speakers and Bluetooth: resample with libsoxr to the output's mixer rate instead of Android's resampler. */
    val matchOutputRate: Boolean = true,
    /** Announce the audio session so Dolby Atmos and system equalizers can attach. */
    val systemAudioEffects: Boolean = true,
    /** Phone audio (speakers, Bluetooth, wired): FFmpeg decoding, kept apart from the DAC choice. */
    val phoneSoftwareDecoder: Boolean = true,
    /** Phone audio resampler quality, kept apart from the DAC choice. */
    val phoneResamplerQuality: UsbResamplerQuality = UsbResamplerQuality.VERY_HIGH,
    val dsdNativeDop: Boolean = true,
    val dsdPcmRate: DsdPcmRate = DsdPcmRate.RATE_176_4,
    val dsdBoost: Boolean = false,
    val phoneDsdPcmRate: DsdPcmRate = DsdPcmRate.RATE_176_4,
    val phoneDsdBoost: Boolean = false,
    val maxSampleRateHz: Int? = null,
    val usbOutputMethod: UsbOutputMethod = UsbOutputMethod.AUTOMATIC,
    val floatLossyDecoding: Boolean = true,
    val dacPreferences: Map<String, DacPreferences> = emptyMap(),
) {
    fun currentDacPreferences() = DacPreferences(
        bitPerfectEnabled = bitPerfectEnabled,
        volumeMode = volumeMode,
        fixedOutputWarningAccepted = fixedOutputWarningAccepted,
        sampleRateMode = sampleRateMode,
        preferredSampleRate = preferredSampleRate,
        maxSampleRateHz = maxSampleRateHz,
        resampleUnsupportedRates = resampleUnsupportedRates,
        resamplerQuality = resamplerQuality,
        bufferProfile = bufferProfile,
        softwareDecoder = softwareDecoder,
        dsdNativeDop = dsdNativeDop,
        dsdPcmRate = dsdPcmRate,
        dsdBoost = dsdBoost,
        usbOutputMethod = usbOutputMethod,
    )

    fun withDacPreferences(preferences: DacPreferences) = copy(
        bitPerfectEnabled = preferences.bitPerfectEnabled,
        volumeMode = preferences.volumeMode,
        fixedOutputWarningAccepted = preferences.fixedOutputWarningAccepted,
        sampleRateMode = preferences.sampleRateMode,
        preferredSampleRate = preferences.preferredSampleRate,
        maxSampleRateHz = preferences.maxSampleRateHz,
        resampleUnsupportedRates = preferences.resampleUnsupportedRates,
        resamplerQuality = preferences.resamplerQuality,
        bufferProfile = preferences.bufferProfile,
        softwareDecoder = preferences.softwareDecoder,
        dsdNativeDop = preferences.dsdNativeDop,
        dsdPcmRate = preferences.dsdPcmRate,
        dsdBoost = preferences.dsdBoost,
        usbOutputMethod = preferences.usbOutputMethod,
    )
}

@Serializable
data class DacPreferences(
    val bitPerfectEnabled: Boolean,
    val volumeMode: UsbVolumeMode,
    val fixedOutputWarningAccepted: Boolean,
    val sampleRateMode: UsbSampleRateMode,
    val preferredSampleRate: Int?,
    val maxSampleRateHz: Int?,
    val resampleUnsupportedRates: Boolean,
    val resamplerQuality: UsbResamplerQuality,
    val bufferProfile: UsbBufferProfile,
    val softwareDecoder: Boolean,
    val dsdNativeDop: Boolean,
    val dsdPcmRate: DsdPcmRate,
    val dsdBoost: Boolean,
    val usbOutputMethod: UsbOutputMethod = UsbOutputMethod.AUTOMATIC,
)

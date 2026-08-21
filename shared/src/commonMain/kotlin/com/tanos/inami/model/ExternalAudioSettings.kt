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
enum class UsbSampleRateMode {
    FOLLOW_SOURCE,
    PREFERRED_RATE,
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
)

package com.tanos.inami.externalaudio

enum class UsbAudioSupportLevel {
    DETECTED,
    PERMISSION_REQUIRED,
    DESCRIPTORS_PARSED,
    CLAIM_WORKS,
    PROBE_WORKS,
    DIRECT_PCM_EXPERIMENTAL,
    DIRECT_PCM_VALIDATED,
    HARDWARE_VOLUME_VALIDATED,
    UNSUPPORTED,
}

enum class UsbDeviceIdentityStrength {
    SESSION,
    DESCRIPTOR,
    SERIAL,
}

enum class ExternalAudioConnectionState {
    NO_DEVICE,
    DEVICE_AVAILABLE,
    PERMISSION_REQUIRED,
    PERMISSION_PENDING,
    OPENING,
    READY,
    PROBING,
    CONFIGURING,
    STREAMING,
    PAUSED,
    RECOVERING,
    DETACHED,
    FALLBACK_ACTIVE,
    STOPPED,
    UNSUPPORTED,
    ERROR,
}

data class UsbAudioFormat(
    val interfaceNumber: Int,
    val alternateSetting: Int,
    val endpointAddress: Int,
    val maximumPacketSize: Int,
    val interval: Int,
    val channelCount: Int,
    val subslotSizeBytes: Int,
    val bitDepth: Int,
    val sampleRatesHz: Set<Int>,
    val usbAudioClassVersion: Int?,
    val audioControlInterfaceNumber: Int? = null,
    /** Every UAC2 clock source this alternate setting can be clocked from. */
    val clockPaths: List<UsbClockPath> = emptyList(),
    /** UAC1 continuous sampling-frequency range, when the descriptor declares one. */
    val continuousRateRange: IntRange? = null,
    val endpointAttributes: Int = 0,
    val feedbackEndpointAddress: Int? = null,
    val feedbackMaximumPacketSize: Int = 0,
    val feedbackInterval: Int = 0,
) {
    val clockSourceId: Int? get() = clockPaths.firstOrNull()?.clockSourceId
}

data class UsbAudioCapabilities(
    val usbAudioClassVersion: Int?,
    val formats: List<UsbAudioFormat>,
    val audioControlInterfaceCount: Int,
    val audioStreamingInterfaceCount: Int,
    val supportsDirectPcmExperimental: Boolean,
    /** Hardware rates per UAC2 clock source, read with GET RANGE while the DAC was claimed. */
    val clockSourceRates: Map<Int, Set<Int>> = emptyMap(),
) {
    /** True when the DAC has separate oscillators (or a selector) for the 44.1 and 48 kHz families. */
    val hasDualClockFamilies: Boolean
        get() = clockSourceRates.size >= 2 ||
            formats.any { format -> format.clockPaths.any { it.selectorId > 0 } }
}

data class UsbAudioDeviceInfo(
    val id: String,
    val identityStrength: UsbDeviceIdentityStrength,
    val displayName: String,
    val vendorId: Int,
    val productId: Int,
    val manufacturerName: String?,
    val productName: String?,
    val hasPermission: Boolean,
    val supportLevel: UsbAudioSupportLevel,
    val capabilities: UsbAudioCapabilities?,
    val error: ExternalAudioError?,
)

sealed interface ExternalAudioError {
    data object NoDevice : ExternalAudioError
    data object PermissionDenied : ExternalAudioError
    data object PermissionLost : ExternalAudioError
    data object DeviceDetached : ExternalAudioError
    data object DeviceBusy : ExternalAudioError
    data object UsbHostUnsupported : ExternalAudioError
    data object DescriptorMalformed : ExternalAudioError
    data object AudioStreamingInterfaceMissing : ExternalAudioError
    data object IsochronousEndpointMissing : ExternalAudioError
    data object InterfaceClaimFailed : ExternalAudioError
    data object AlternateSettingFailed : ExternalAudioError
    data object NativeBackendUnavailable : ExternalAudioError
    data object DirectOutputNotVerified : ExternalAudioError
    data object UnsupportedPcmFormat : ExternalAudioError
    data object HardwareVolumeUnavailable : ExternalAudioError
    data object TransferStalled : ExternalAudioError
    data object ReconnectTimedOut : ExternalAudioError
    data object MultipleDevicesRequireSelection : ExternalAudioError
    data class NativeFailure(val operation: String, val code: Int) : ExternalAudioError
}

data class UsbAudioProbeResult(
    val supportLevel: UsbAudioSupportLevel,
    val interfaceClaimed: Boolean,
    val alternateSettingSelected: Boolean,
    val isochronousSubmissionVerified: Boolean,
    val error: ExternalAudioError?,
    val clockSourceRates: Map<Int, Set<Int>> = emptyMap(),
    val kernelDriverDetached: Boolean = false,
)

data class UsbAudioDiagnostics(
    val media3IntegrationMode: String = "AudioOutputProvider",
    val media3Version: String = "1.9.0",
    val providerApiAvailable: Boolean = true,
    val attachedSupportedDeviceCount: Int = 0,
    val selectedLogicalDeviceIdStrength: UsbDeviceIdentityStrength? = null,
    val ordinaryClaimResult: String = "Not attempted",
    val disconnectAndClaimAttempted: Boolean = false,
    val sourceFormat: UsbPcmRequest? = null,
    val outputFormat: UsbAudioFormat? = null,
    val outputPlan: UsbOutputPlan? = null,
    val streamStats: UsbDirectStreamStats = UsbDirectStreamStats(),
    val directPcmActive: Boolean = false,
    val bitPerfectRequested: Boolean = false,
    val bitPerfectActive: Boolean = false,
    val bitPerfectInactiveReason: String? = null,
    val fallbackReason: String? = null,
    val lastError: ExternalAudioError? = null,
    val lastEvent: String = "External audio idle",
)

data class ExternalAudioState(
    val devices: List<UsbAudioDeviceInfo> = emptyList(),
    val selectedDeviceId: String? = null,
    val permissionPendingDeviceId: String? = null,
    val connectionState: ExternalAudioConnectionState = ExternalAudioConnectionState.NO_DEVICE,
    val activeRequest: UsbPcmRequest? = null,
    val activeFormat: UsbAudioFormat? = null,
    val diagnostics: UsbAudioDiagnostics = UsbAudioDiagnostics(),
)

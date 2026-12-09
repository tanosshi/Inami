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
    val implicitFeedback: UsbImplicitFeedback? = null,
    /** UAC1: the endpoint accepts SET_CUR sampling frequency; without it the rate is fixed by the alternate setting. */
    val sampleRateControl: Boolean = true,
) {
    val clockSourceId: Int? get() = clockPaths.firstOrNull()?.clockSourceId

    /** Endpoint synchronisation type from bmAttributes: 0 none, 1 asynchronous, 2 adaptive, 3 synchronous. */
    val syncType: Int get() = (endpointAttributes shr 2) and 0x3

    val bytesPerFrame: Int get() = channelCount * subslotSizeBytes
}

data class UsbImplicitFeedback(
    val interfaceNumber: Int,
    val alternateSetting: Int,
    val endpointAddress: Int,
    val maximumPacketSize: Int,
    val interval: Int,
    val frameBytes: Int,
)

enum class UsbNonPcmKind(val label: String) {
    RAW_DSD("Native DSD"),
    VENDOR_DSD("Native DSD (vendor)"),
    IEEE_FLOAT("IEEE float"),
    OTHER("Non-PCM"),
}

data class UsbNonPcmAlternate(
    val interfaceNumber: Int,
    val alternateSetting: Int,
    val kind: UsbNonPcmKind,
    val bitDepth: Int,
)

data class UsbClockSource(val id: Int, val attributes: Int, val controls: Int) {
    val frequencyWritable: Boolean get() = (controls and 0x2) != 0
    val validityReadable: Boolean get() = ((controls shr 2) and 0x1) != 0
    val internalFixed: Boolean get() = (attributes and 0x3) == 0x1
}

data class UsbClockSelector(val id: Int, val pins: Int, val controls: Int) {
    val readable: Boolean get() = (controls and 0x1) != 0
    val writable: Boolean get() = (controls and 0x2) != 0
}

data class UsbAlternateProbe(
    val interfaceNumber: Int,
    val alternateSetting: Int,
    val sampleRateHz: Int,
    val code: Int,
) {
    val passed: Boolean get() = code == 0
}

data class UsbAudioCapabilities(
    val usbAudioClassVersion: Int?,
    val formats: List<UsbAudioFormat>,
    val audioControlInterfaceCount: Int,
    val audioStreamingInterfaceCount: Int,
    val supportsDirectPcmExperimental: Boolean,
    /** Hardware rates per UAC2 clock source, read with GET RANGE while the DAC was claimed. */
    val clockSourceRates: Map<Int, Set<Int>> = emptyMap(),
    val vendorId: Int = 0,
    val productId: Int = 0,
    val quirkFlags: Int = 0,
    val highSpeed: Boolean? = null,
    val configurationValue: Int = 1,
    val nonPcmAlternates: List<UsbNonPcmAlternate> = emptyList(),
    val clockSources: Map<Int, UsbClockSource> = emptyMap(),
    val clockSelectors: Map<Int, UsbClockSelector> = emptyMap(),
    val alternateProbes: List<UsbAlternateProbe> = emptyList(),
) {
    fun probeAllows(format: UsbAudioFormat, rateHz: Int): Boolean {
        val results = alternateProbes.filter {
            it.interfaceNumber == format.interfaceNumber && it.alternateSetting == format.alternateSetting
        }
        if (results.isEmpty()) return true
        val family = results.filter { (it.sampleRateHz % 11_025 == 0) == (rateHz % 11_025 == 0) }
        return (family.ifEmpty { results }).any(UsbAlternateProbe::passed)
    }

    val hasNativeDsdAlternate: Boolean
        get() = nonPcmAlternates.any { it.kind == UsbNonPcmKind.RAW_DSD || it.kind == UsbNonPcmKind.VENDOR_DSD }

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
    val descriptorHex: String? = null,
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
    /** Android opened the output, but not exclusively or at the format that was asked for. */
    data class ExclusiveDenied(val reason: String) : ExternalAudioError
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
    val highSpeed: Boolean? = null,
    val alternateProbes: List<UsbAlternateProbe> = emptyList(),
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
    val androidUsbDriver: Boolean = false,
    val androidUsbDriverReason: String? = null,
    /** True while the phone's own output runs as an exclusive AAudio stream, bypassing Android's mixer. */
    val exclusiveActive: Boolean = false,
    val exclusiveReason: String? = null,
    val lastError: ExternalAudioError? = null,
    val lastEvent: String = "External audio idle",
    /** Who owns each USB interface right now (snd-usb-audio, usbfs, none). */
    val ownershipReport: String? = null,
    /** USB outputs Android currently reports, with their encodings and rates. */
    val halReport: String? = null,
    /** Attached system audio effects that can reconfigure the USB route (Dolby Atmos and peers). */
    val effectSessions: String? = null,
    /** True when Android's USB audio HAL held the DAC during the last claim attempt. */
    val halBusy: Boolean = false,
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

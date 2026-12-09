package com.tanos.inami.externalaudio

import kotlinx.coroutines.flow.StateFlow

interface ExternalAudioManager {
    val state: StateFlow<ExternalAudioState>

    fun refresh()
    fun selectDevice(deviceId: String?)
    /** Selects the saved DAC again, matching it by vendor and product when its identity changed. */
    fun restorePreferredDevice(deviceId: String): Boolean
    fun requestPermission(deviceId: String)
    fun probe(deviceId: String)
    /** Checks who owns the DAC's interfaces and whether Inami can claim them; updates diagnostics only. */
    fun checkOwnership()
    /** Plans delivery to the selected DAC, or null when it cannot take the stream directly. */
    fun planOutput(request: UsbPcmRequest, targetRateHz: Int, allowResampling: Boolean): UsbOutputPlan?
    @Throws(ExternalAudioStreamException::class)
    fun openDirectStream(request: UsbDirectStreamRequest): ExternalAudioStream
    fun closeActiveStream()
    fun releaseToAndroid()
    /** Refreshes live stream counters for diagnostics; cheap and safe to call repeatedly. */
    fun pollStreamStats()
    fun updateRoutingDiagnostics(
        bitPerfectRequested: Boolean,
        bitPerfectActive: Boolean,
        bitPerfectInactiveReason: String?,
        fallbackReason: String?,
        androidUsbDriver: Boolean = false,
        androidUsbDriverReason: String? = null,
        exclusiveActive: Boolean = false,
        exclusiveReason: String? = null,
    )
    fun resetDeviceSelection()
    fun diagnosticsReport(): String
}

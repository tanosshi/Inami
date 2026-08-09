package com.tanos.inami.externalaudio

import kotlinx.coroutines.flow.StateFlow

interface ExternalAudioManager {
    val state: StateFlow<ExternalAudioState>

    fun refresh()
    fun selectDevice(deviceId: String?)
    fun requestPermission(deviceId: String)
    fun probe(deviceId: String)
    fun findDirectFormat(request: UsbPcmRequest): UsbAudioFormat?
    @Throws(ExternalAudioStreamException::class)
    fun openDirectStream(request: UsbDirectStreamRequest): ExternalAudioStream
    fun closeActiveStream()
    fun updateRoutingDiagnostics(
        bitPerfectRequested: Boolean,
        bitPerfectActive: Boolean,
        bitPerfectInactiveReason: String?,
        fallbackReason: String?,
    )
    fun resetDeviceSelection()
    fun diagnosticsReport(): String
}

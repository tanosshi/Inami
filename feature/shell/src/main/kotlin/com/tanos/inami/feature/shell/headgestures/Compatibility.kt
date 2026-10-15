package com.tanos.inami.feature.shell.headgestures

import com.tanos.inami.playback.headgesture.BluetoothAvailability
import com.tanos.inami.playback.headgesture.BudsDevice
import com.tanos.inami.playback.headgesture.HeadTrackerDiagnostics
import com.tanos.inami.playback.headgesture.HeadTrackerFailure
import com.tanos.inami.playback.headgesture.HeadTrackerState

/** "Are these buds sending head data?" One answer, with the fix that applies. */
sealed interface Compatibility {
    data object NoHardware : Compatibility
    data object BluetoothOff : Compatibility
    data class PermissionMissing(val permanentlyDenied: Boolean) : Compatibility
    data object NoBuds : Compatibility
    data class NotConnected(val device: BudsDevice) : Compatibility
    data class Connecting(val device: BudsDevice, val reconnecting: Boolean) : Compatibility
    data class Unsupported(val device: BudsDevice) : Compatibility
    data class Busy(val device: BudsDevice, val retrying: Boolean) : Compatibility
    data class NoData(val device: BudsDevice, val wearing: Boolean?) : Compatibility
    data class SensorStuck(val device: BudsDevice) : Compatibility
    data class Patchy(val device: BudsDevice, val rateHz: Float, val dropRatio: Float) : Compatibility
    data class OneBud(val device: BudsDevice, val rateHz: Float) : Compatibility
    data class Live(val device: BudsDevice, val rateHz: Float) : Compatibility

    val isLive: Boolean get() = this is Live || this is Patchy || this is OneBud

    /** States where "Fix it for me" has automatic steps to try. */
    val canAutoFix: Boolean
        get() = this is Unsupported || this is Busy || this is NoData || this is SensorStuck || this is Patchy

    companion object {
        const val NO_DATA_AFTER_MS = 5_000L
        const val SENSOR_STUCK_WINDOW_MS = 30_000L
        const val PATCHY_DROP_RATIO = 0.05f
        const val PATCHY_MOVING_RATE_HZ = 5f

        fun resolve(
            tracker: HeadTrackerState,
            bluetooth: BluetoothAvailability,
            permissionGranted: Boolean,
            permanentlyDenied: Boolean,
            connectRequested: Boolean,
            device: BudsDevice?,
            diagnostics: HeadTrackerDiagnostics,
            moving: Boolean,
            nowMs: Long,
        ): Compatibility {
            if (bluetooth == BluetoothAvailability.NO_ADAPTER) return NoHardware
            if (!permissionGranted) return PermissionMissing(permanentlyDenied)
            if (bluetooth == BluetoothAvailability.OFF) return BluetoothOff
            if (device == null) return NoBuds
            if (!connectRequested) return NotConnected(device)
            return when (tracker) {
                HeadTrackerState.Idle -> Connecting(device, reconnecting = false)
                is HeadTrackerState.Connecting ->
                    if (!device.audioConnected && tracker.attempt > 1) NoBuds else Connecting(device, tracker.attempt > 1)
                is HeadTrackerState.Connected -> {
                    val attachedAt = tracker.attachedAtMs
                    if (attachedAt != null && nowMs - attachedAt > NO_DATA_AFTER_MS) {
                        NoData(device, diagnostics.wearing)
                    } else {
                        Connecting(device, reconnecting = false)
                    }
                }
                is HeadTrackerState.Streaming -> {
                    val stuckAt = diagnostics.sensorStuckAtMs
                    when {
                        stuckAt != null && nowMs - stuckAt < SENSOR_STUCK_WINDOW_MS -> SensorStuck(device)
                        diagnostics.wearing == false -> OneBud(device, tracker.rateHz)
                        diagnostics.recentDropRatio > PATCHY_DROP_RATIO ||
                            (moving && tracker.rateHz < PATCHY_MOVING_RATE_HZ) ->
                            Patchy(device, tracker.rateHz, diagnostics.recentDropRatio)
                        else -> Live(device, tracker.rateHz)
                    }
                }
                is HeadTrackerState.Error -> when (tracker.failure) {
                    HeadTrackerFailure.NO_ADAPTER -> NoHardware
                    HeadTrackerFailure.BLUETOOTH_OFF -> BluetoothOff
                    HeadTrackerFailure.NO_PERMISSION -> PermissionMissing(permanentlyDenied)
                    HeadTrackerFailure.NO_BUDS -> NoBuds
                    HeadTrackerFailure.UNSUPPORTED -> if (device.audioConnected) Unsupported(device) else NoBuds
                    HeadTrackerFailure.REFUSED ->
                        if (device.audioConnected) Busy(device, tracker.retryAtMs != null) else NoBuds
                    HeadTrackerFailure.CONNECTION_LOST -> when {
                        tracker.retryAtMs != null -> Connecting(device, reconnecting = true)
                        device.audioConnected -> Busy(device, retrying = false)
                        else -> NoBuds
                    }
                }
            }
        }
    }
}

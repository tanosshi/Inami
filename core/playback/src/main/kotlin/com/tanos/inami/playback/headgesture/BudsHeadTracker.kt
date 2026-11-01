package com.tanos.inami.playback.headgesture

import com.tanos.inami.model.BudSide
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

data class BudsDevice(
    val address: String,
    val name: String,
    /** The bud advertises Samsung's control service; the cache can be stale or missing. */
    val advertisesService: Boolean,
    /** Currently playing media audio over Bluetooth. */
    val audioConnected: Boolean,
)

enum class BluetoothAvailability { NO_ADAPTER, OFF, ON }

enum class HeadTrackerFailure {
    NO_ADAPTER,
    BLUETOOTH_OFF,
    NO_PERMISSION,
    NO_BUDS,
    /** No control service and the connection failed: these buds likely can't share head tracking. */
    UNSUPPORTED,
    /** The service exists but the connection was refused, typically while another app holds it. */
    REFUSED,
    CONNECTION_LOST,
}

sealed interface HeadTrackerState {
    data object Idle : HeadTrackerState

    data class Connecting(val device: BudsDevice, val attempt: Int) : HeadTrackerState

    /** Connected; [attachedAtMs] is set while waiting for the first sample after attach. */
    data class Connected(val device: BudsDevice, val attachedAtMs: Long?) : HeadTrackerState

    data class Streaming(val device: BudsDevice, val rateHz: Float) : HeadTrackerState

    /** [retryAtMs] is null once retries stopped; [restart] tries again. */
    data class Error(
        val failure: HeadTrackerFailure,
        val device: BudsDevice?,
        val detail: String?,
        val retryAtMs: Long?,
    ) : HeadTrackerState
}

/**
 * One orientation sample. [orientation] is in the right-handed world frame (see [BudsWorldFrame]).
 * [side] is the primary bud sending it, when known; [session] changes whenever the reference frame may
 * have moved (attach, primary bud switch, a jump no head can make), so poses must restart.
 */
data class HeadSample(
    val timeMs: Long,
    val orientation: Quaternion,
    val raw: Quaternion,
    val side: BudSide? = null,
    val session: Int = 0,
)

data class HeadTrackerDiagnostics(
    val framesById: Map<Int, Int> = emptyMap(),
    val totalFrames: Int = 0,
    val sequenceBreaks: Int = 0,
    val crcErrors: Int = 0,
    /** Share of dropped frames over the last 10 s, 0..1. */
    val recentDropRatio: Float = 0f,
    val rateHz: Float = 0f,
    /** Null until the buds report wear on/off. */
    val wearing: Boolean? = null,
    val sensorStuckAtMs: Long? = null,
    val lastCalibrationEvent: Int? = null,
    val lastAck: Int? = null,
    val lastError: String? = null,
)

/**
 * The single owner of the RFCOMM link to the buds. Streaming starts with SPATIAL_AUDIO_CONTROL attach
 * alone: SET_SPATIAL_AUDIO is never sent, because it switches the user's 360 Audio setting. Clients [acquire] it while they need data and
 * [release] it afterwards; the link closes when nobody holds it. Never runs I/O on the caller.
 */
interface BudsHeadTracker {
    val state: StateFlow<HeadTrackerState>
    val samples: SharedFlow<HeadSample>
    val diagnostics: StateFlow<HeadTrackerDiagnostics>
    val bluetooth: StateFlow<BluetoothAvailability>
    val candidates: StateFlow<List<BudsDevice>>

    /** The earbud currently streaming head data, from the buds' status messages; null until reported. */
    val primaryBud: StateFlow<BudSide?>

    /** The saved buds if present, otherwise the best candidate. */
    val device: StateFlow<BudsDevice?>
    val owners: StateFlow<Set<String>>

    fun hasPermission(): Boolean

    /** Re-reads bonded devices and permission, e.g. after a permission grant. */
    fun refresh()

    fun selectDevice(device: BudsDevice)

    /** Holds the link; with [stream] false it only connects (used by the debug panel). */
    fun acquire(owner: String, stream: Boolean = true)

    fun release(owner: String)

    /** Drops the connection and retries immediately, resetting the backoff. */
    fun restart()

    /** Detaches and attaches again on the open connection. */
    fun reattach()

    /** Asks the buds for fresh service records, since the UUID cache can be stale. */
    fun refreshDeviceInfo()

    /** The last ~2,000 raw frames as `"%10.4f >> fd 29 …"` lines (>> from buds, << to buds). */
    fun rawFrameLog(): String
}

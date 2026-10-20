package com.tanos.inami.data

import android.content.IntentSender
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * App-wide owner of "delete from device". Android 11+ deletes MediaStore files only after a system consent
 * prompt, which must outlive the screen or sheet that asked for it, so one shell host launches [pending].
 */
interface DeviceDeleteRequests {
    val pending: StateFlow<DeviceDeleteConsent?>
    val results: SharedFlow<DeviceDeleteResult>

    fun delete(songIds: List<Long>)

    /** Called once the host has handed [pending] to the system, so a recreated host does not launch it again. */
    fun onConsentLaunched()

    fun onConsentResult(granted: Boolean)
}

data class DeviceDeleteConsent(
    val intentSender: IntentSender,
    val songIds: List<Long>,
    val remainingIds: List<Long>,
    val launched: Boolean = false,
)

sealed interface DeviceDeleteResult {
    data class Finished(val deleted: Int, val failed: Int) : DeviceDeleteResult

    data object Declined : DeviceDeleteResult
}

package com.tanos.inami.remote.ui

import com.tanos.inami.remote.session.InamiDevice
import com.tanos.inami.remote.session.InamiDeviceStatus
import com.tanos.inami.remote.session.InamiSession
import com.tanos.inami.remote.session.RemoteSessionMode
import com.tanos.inami.remote.session.RemoteTarget
import com.tanos.inami.remote.session.RemoteTargetError
import com.tanos.inami.remote.session.RemoteTargetValidation
import com.tanos.inami.remote.session.RemoteTargetValidator

/** One row of the device selector. [action] is the trailing button text, if the row has one. */
data class DeviceSelectorEntry(
    val device: InamiDevice,
    val active: Boolean,
    val status: String,
    val playing: Boolean,
    val action: String?,
    /** This device is playing the entry's library right now (Play here). */
    val playingHere: Boolean = false,
)

/** The device selector's sections (FOCUS §29): this device, nearby unpaired hosts, paired devices. */
data class DeviceSelectorModel(
    val thisDeviceName: String,
    val thisDeviceActive: Boolean,
    /** This device's own player is playing, even while another device is being controlled. */
    val thisDevicePlaying: Boolean = false,
    val nearby: List<DeviceSelectorEntry>,
    val paired: List<DeviceSelectorEntry>,
)

/**
 * Builds the selector from the session manager's state. Every device appears once: known devices
 * (paired, or revoked but remembered) under Paired, announced-only devices under Nearby.
 */
fun deviceSelectorModel(
    thisDeviceName: String,
    session: InamiSession,
    devices: List<InamiDevice>,
    thisDevicePlaying: Boolean = false,
): DeviceSelectorModel {
    val activeId = (session as? InamiSession.Remote)?.device?.id
    val playingHereId = activeId?.takeIf { (session as InamiSession.Remote).mode == RemoteSessionMode.PLAY_HERE }
    fun entry(device: InamiDevice, action: String?): DeviceSelectorEntry = DeviceSelectorEntry(
        device = device,
        active = device.id == activeId,
        status = if (device.id == playingHereId) "Playing here" else RemoteUiText.status(device.status),
        playing = device.knownPlaying,
        action = action,
        playingHere = device.id == playingHereId,
    )
    val (paired, nearby) = devices.distinctBy { it.id }.partition { it.paired || it.status == InamiDeviceStatus.REVOKED }
    return DeviceSelectorModel(
        thisDeviceName = thisDeviceName.ifBlank { "This device" },
        thisDeviceActive = session is InamiSession.Local,
        thisDevicePlaying = thisDevicePlaying,
        nearby = nearby.map { entry(it, action = if (it.id == activeId) null else "Connect") },
        paired = paired.map { device ->
            entry(device, action = if (device.status == InamiDeviceStatus.REVOKED && device.id != activeId) "Pair" else null)
        },
    )
}

/**
 * Validates the manual Host/IP and Port fields (FOCUS §57, §92). The port field must be digits; the
 * host goes through [RemoteTargetValidator], so schemes, paths and credentials are rejected.
 */
fun validateManualTarget(host: String, port: String): RemoteTargetValidation {
    val portText = port.trim()
    if (host.isBlank()) return RemoteTargetValidation.Invalid(RemoteTargetError.EMPTY)
    if (portText.isEmpty()) return RemoteTargetValidation.Invalid(RemoteTargetError.MISSING_PORT)
    val number = portText.takeIf { it.length <= 5 && it.all { char -> char in '0'..'9' } }?.toInt()
        ?: return RemoteTargetValidation.Invalid(RemoteTargetError.INVALID_PORT)
    return RemoteTargetValidator.validate(host, number)
}

/** The validated target, or null; convenience for callers that already showed the error. */
fun RemoteTargetValidation.targetOrNull(): RemoteTarget? = (this as? RemoteTargetValidation.Valid)?.target

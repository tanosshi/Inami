package com.tanos.inami.remote.ui

import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.session.InamiDeviceStatus
import com.tanos.inami.remote.session.InamiSession
import com.tanos.inami.remote.session.RemoteSessionMode

/**
 * Small user-facing labels for Remote devices and sessions (FOCUS §30-31, §131-132, §174). Pure
 * functions so every label is unit-tested and screens stay free of wording decisions.
 */
object RemoteUiText {
    /** Device selector status labels (FOCUS §30). */
    fun status(status: InamiDeviceStatus): String = when (status) {
        InamiDeviceStatus.THIS_DEVICE -> "This device"
        InamiDeviceStatus.AVAILABLE -> "Available"
        InamiDeviceStatus.PAIRING -> "Pairing"
        InamiDeviceStatus.CONNECTING -> "Connecting"
        InamiDeviceStatus.CONNECTED -> "Connected"
        InamiDeviceStatus.RECONNECTING -> "Reconnecting"
        InamiDeviceStatus.OFFLINE -> "Offline"
        InamiDeviceStatus.PERMISSION_CHANGED -> "Permission changed"
        InamiDeviceStatus.UPDATE_REQUIRED -> "Update Inami here"
        InamiDeviceStatus.HOST_UPDATE_REQUIRED -> "Update required"
        InamiDeviceStatus.PROTOCOL_INCOMPATIBLE -> "Incompatible version"
        InamiDeviceStatus.REVOKED -> "Revoked"
    }

    /** Platform names as users know them; unknown values fall back to a neutral label. */
    fun platform(platform: String): String = when (platform.trim().uppercase()) {
        "ANDROID" -> "Android"
        "WINDOWS" -> "Windows"
        "LINUX" -> "Linux"
        "MACOS" -> "macOS"
        else -> "Inami device"
    }

    /** The subtle Remote indicator, e.g. `Galaxy S24+ · Remote` (FOCUS §31); null while local. */
    fun targetLabel(session: InamiSession): String? = (session as? InamiSession.Remote)?.let {
        if (it.mode == RemoteSessionMode.PLAY_HERE) "Playing here · ${it.device.displayName}'s library"
        else "${it.device.displayName} · Remote"
    }

    /** Closest predefined access level for what the host currently shares (FOCUS §61). */
    fun access(capabilities: RemoteCapabilities): String = when {
        capabilities.playlistBrowsing || capabilities.playlistEditing -> "Library & playlists"
        capabilities.libraryBrowsing -> "Library"
        capabilities.playback || capabilities.queueEditing -> "Playback only"
        else -> "No access"
    }

    /** Relative time for cache freshness: `just now`, `5 min ago`, `3 h ago`, `2 days ago`. */
    fun ago(epochMs: Long?, nowEpochMs: Long): String {
        if (epochMs == null) return "Never"
        val minutes = (nowEpochMs - epochMs).coerceAtLeast(0) / MINUTE_MS
        return when {
            minutes < 1 -> "just now"
            minutes < 60 -> "$minutes min ago"
            minutes < 24 * 60 -> "${minutes / 60} h ago"
            minutes < 2 * 24 * 60 -> "yesterday"
            else -> "${minutes / (24 * 60)} days ago"
        }
    }

    /** Pairing code as shown on both devices: `381 294`. */
    fun pairingCode(code: String): String = code.chunked(3).joinToString(" ")

    private const val MINUTE_MS = 60_000L
}

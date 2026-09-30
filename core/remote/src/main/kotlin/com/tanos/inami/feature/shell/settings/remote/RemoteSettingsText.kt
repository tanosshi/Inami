package com.tanos.inami.feature.shell.settings.remote

import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import com.tanos.inami.remote.ui.RemoteUiText

/** Labels and input checks for the Remote settings page (FOCUS §53, §60-61, §125-126, §174). */
object RemoteSettingsText {
    const val NOT_AVAILABLE = "Not available yet on this device"
    /** Hosts without background availability (Windows): shared only while the app runs. */
    const val AVAILABLE_WHILE_OPEN = "Available while Inami is open. The first time, Windows may ask to allow Inami on your network."

    /** How many songs other devices may stream or save from this one at the same time. */
    val TRANSFER_CHOICES = listOf(1, 2, 3, 4)

    fun transfers(count: Int): String = if (count == 1) "1 at a time" else "$count at a time"
    const val MAX_DEVICE_NAME_LENGTH = 128

    /** Permissions a Custom access level can grant from this page; dangerous ones stay off (FOCUS §62). */
    val CUSTOM_PERMISSIONS: List<RemotePermission> = listOf(
        RemotePermission.PLAYBACK_CONTROL,
        RemotePermission.QUEUE_EDIT,
        RemotePermission.LIBRARY_BROWSE,
        RemotePermission.PLAYLIST_EDIT,
        RemotePermission.FAVOURITES_EDIT,
        RemotePermission.LISTENING_HISTORY,
    )

    fun accessLevel(level: RemoteAccessLevel): String = when (level) {
        RemoteAccessLevel.PLAYBACK_ONLY -> "Playback only"
        RemoteAccessLevel.LIBRARY -> "Library"
        RemoteAccessLevel.LIBRARY_AND_PLAYLISTS -> "Library & playlists"
        RemoteAccessLevel.FULL_CONTROL -> "Full control"
        RemoteAccessLevel.CUSTOM -> "Custom"
    }

    fun accessLevelDescription(level: RemoteAccessLevel): String = when (level) {
        RemoteAccessLevel.PLAYBACK_ONLY -> "Play, pause, skip and change the queue"
        RemoteAccessLevel.LIBRARY -> "Playback, plus browsing the library and listening history"
        RemoteAccessLevel.LIBRARY_AND_PLAYLISTS -> "Library, plus editing playlists and favourites"
        RemoteAccessLevel.FULL_CONTROL -> "Everything Remote can do today"
        RemoteAccessLevel.CUSTOM -> "Choose each permission yourself"
    }

    fun permission(permission: RemotePermission): String = when (permission) {
        RemotePermission.PLAYBACK_CONTROL -> "Control playback"
        RemotePermission.QUEUE_EDIT -> "Change the queue"
        RemotePermission.LIBRARY_BROWSE -> "Browse the library"
        RemotePermission.PLAYLIST_EDIT -> "Edit playlists"
        RemotePermission.FAVOURITES_EDIT -> "Edit favourites"
        RemotePermission.LISTENING_HISTORY -> "See listening history"
        RemotePermission.METADATA_EDIT -> "Edit song details"
        RemotePermission.FILE_ACTIONS -> "Manage files"
        RemotePermission.DOWNLOADS -> "Download music"
        RemotePermission.DIAGNOSTICS -> "See diagnostics"
        RemotePermission.SETTINGS_CHANGE -> "Change settings"
        RemotePermission.AUDIO_STREAM -> "Stream audio"
        RemotePermission.AUDIO_DOWNLOAD -> "Save audio"
    }

    /** `192.168.1.82:3001`, one line per address; null while not running. */
    fun addresses(addresses: List<String>, port: Int?): String? {
        if (port == null) return null
        return addresses.filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }?.joinToString("\n") { "$it:$port" }
            ?: "Port $port"
    }

    fun connectedDevices(count: Int): String = "Connected devices: ${count.coerceAtLeast(0)}"

    /** One line under a paired device: platform, access and last connection, or its revoked state. */
    fun pairedDeviceSummary(device: RemotePairedDeviceUi, nowEpochMs: Long): String {
        val platform = RemoteUiText.platform(device.platform)
        if (device.revoked) return "$platform · Access revoked"
        val lastConnected = if (device.connected) "Connected now" else device.lastConnectedEpochMs?.let { "Last connected ${RemoteUiText.ago(it, nowEpochMs)}" }
            ?: "Never connected"
        return listOf(platform, accessLevel(device.accessLevel), lastConnected).joinToString(" · ")
    }

    /** Null when valid, otherwise the problem in plain words. */
    fun deviceNameError(name: String): String? = when {
        name.isBlank() -> "Enter a name"
        name.trim().length > MAX_DEVICE_NAME_LENGTH -> "Use at most $MAX_DEVICE_NAME_LENGTH characters"
        name.any(Char::isISOControl) -> "Remove line breaks and control characters"
        else -> null
    }

    /** The port in 1..65535, or null. */
    fun parsePort(text: String): Int? {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.length > 5 || trimmed.any { it !in '0'..'9' }) return null
        return trimmed.toInt().takeIf { it in 1..65_535 }
    }
}

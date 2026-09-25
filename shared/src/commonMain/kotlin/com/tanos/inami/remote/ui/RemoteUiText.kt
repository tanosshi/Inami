package com.tanos.inami.remote.ui

import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.session.InamiDeviceStatus
import com.tanos.inami.remote.session.InamiSession
import com.tanos.inami.remote.session.RemoteSessionMode
import com.tanos.inami.remote.sync.RemoteSyncCollection
import com.tanos.inami.remote.sync.RemoteSyncProgress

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

    /**
     * Sync line for the active Remote session (FOCUS §132), or null when nothing needs saying:
     * background deltas and an idle connected session stay silent.
     */
    fun syncStatus(session: InamiSession, progress: RemoteSyncProgress): String? {
        val remote = session as? InamiSession.Remote ?: return null
        val device = remote.device.displayName
        return when (remote) {
            is InamiSession.RemoteOfflineCache ->
                if (remote.hostStopped) "Remote access is turned off on $device · Showing saved library"
                else "Offline · Showing cached library"
            is InamiSession.RemoteReconnecting -> "Reconnecting to $device…"
            is InamiSession.RemoteConnected -> when (progress) {
                is RemoteSyncProgress.Snapshot ->
                    if (progress.initial) "Syncing $device… ${collection(progress.collection)} ${count(progress.loaded, progress.total)}"
                    else "Updating remote library…"
                is RemoteSyncProgress.Failed -> RemoteErrorMessages.forCode(progress.code, device)
                RemoteSyncProgress.Idle, is RemoteSyncProgress.Delta -> null
            }
            is InamiSession.Connecting, is InamiSession.Pairing, is InamiSession.ConnectionFailed -> null
        }
    }

    /** 0..1 progress of an initial snapshot with a known total, else null. */
    fun syncFraction(session: InamiSession, progress: RemoteSyncProgress): Float? {
        if (session !is InamiSession.RemoteConnected || progress !is RemoteSyncProgress.Snapshot || !progress.initial) return null
        val total = progress.total ?: return null
        if (total <= 0) return null
        return (progress.loaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    /** Pairing code as shown on both devices: `381 294`. */
    fun pairingCode(code: String): String = code.chunked(3).joinToString(" ")

    fun collection(collection: RemoteSyncCollection): String = when (collection) {
        RemoteSyncCollection.SONGS -> "Songs"
        RemoteSyncCollection.ALBUMS -> "Albums"
        RemoteSyncCollection.ARTISTS -> "Artists"
        RemoteSyncCollection.GENRES -> "Genres"
        RemoteSyncCollection.FOLDERS -> "Folders"
        RemoteSyncCollection.PLAYLISTS -> "Playlists"
        RemoteSyncCollection.PLAYLIST_ITEMS -> "Playlist songs"
        RemoteSyncCollection.FAVORITES -> "Favourites"
        RemoteSyncCollection.HISTORY -> "History"
    }

    private fun count(loaded: Int, total: Long?): String = if (total != null && total >= 0) "$loaded / $total" else "$loaded"

    private const val MINUTE_MS = 60_000L
}

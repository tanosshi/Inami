package com.tanos.inami.app

import androidx.compose.runtime.staticCompositionLocalOf
import com.tanos.inami.remote.protocol.LocalCapabilities
import com.tanos.inami.remote.protocol.RemoteCapabilities

data class BackendUiPolicy(
    val remote: Boolean = false,
    val capabilities: RemoteCapabilities = LocalCapabilities,
    val connected: Boolean = true,
    val artworkAllowed: Boolean = capabilities.artwork,
) {
    val playback get() = connected && capabilities.playback
    val queueEditing get() = connected && capabilities.queueEditing
    val favoritesEditing get() = connected && capabilities.favoritesEditing
    val playlistEditing get() = connected && capabilities.playlistEditing
    val localFiles get() = !remote
    val recycleSongs get() = !remote || (connected && capabilities.fileActions)
    val remoteSongInfo get() = remote && connected && capabilities.metadataEditing && capabilities.libraryBrowsing
    val remoteDownloads get() = remote && connected && capabilities.downloads && capabilities.libraryBrowsing
}

val LocalBackendUiPolicy = staticCompositionLocalOf { BackendUiPolicy() }

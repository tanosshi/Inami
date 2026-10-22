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

/** False when deleting a song removes it from the device straight away instead of moving it to the recycling bin. */
val LocalRecycleBinEnabled = staticCompositionLocalOf { true }

/** What a delete confirmation tells the user happens to [count] songs. */
fun deleteOutcomeText(count: Int, binEnabled: Boolean): String = when {
    binEnabled && count == 1 -> "It moves to the recycling bin, where you can restore it."
    binEnabled -> "They move to the recycling bin, where you can restore them."
    count == 1 -> "It is deleted from this device for good. This can't be undone."
    else -> "They are deleted from this device for good. This can't be undone."
}

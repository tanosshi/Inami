package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
data class RemoteSettings(
    val enabled: Boolean = false,
    val startAutomatically: Boolean = false,
    val keepAvailableInBackground: Boolean = false,
    val deviceName: String = "Inami",
    val port: Int = DEFAULT_REMOTE_PORT,
    val discoveryEnabled: Boolean = true,
    val requirePairingApproval: Boolean = true,
    val sharing: RemoteSharingSettings = RemoteSharingSettings(),
) {
    init {
        require(port in 1..65_535) { "Remote port must be between 1 and 65535" }
    }

    companion object {
        const val DEFAULT_REMOTE_PORT = 3001
    }
}

@Serializable
data class RemoteSharingSettings(
    /** Off: paired devices can browse but never play, pause, seek or change the queue here (G09). */
    val allowPlaybackControl: Boolean = true,
    val sendMetadata: Boolean = true,
    val allowLookupIdentity: Boolean = true,
    val sendArtwork: Boolean = true,
    /** Off serves large artwork requests at medium size, to save the host's data and battery. */
    val fullSizeArtwork: Boolean = true,
    val sendLyrics: Boolean = true,
    val sendListeningHistory: Boolean = true,
    val sendPlayStatistics: Boolean = true,
    val hideFilePaths: Boolean = true,
    val fullLibraryAccess: Boolean = true,
    val playlistAccess: Boolean = true,
    val audio: RemoteAudioSharingSettings = RemoteAudioSharingSettings(),
)

@Serializable
data class RemoteAudioSharingSettings(
    val allowStreaming: Boolean = true,
    val allowFullFileDownloads: Boolean = true,
    val allowLookupIdentity: Boolean = true,
    val wifiLanOnly: Boolean = true,
    val originalQuality: Boolean = true,
    val maximumSimultaneousTransfers: Int = 2,
) {
    init {
        require(maximumSimultaneousTransfers in 1..8) {
            "Maximum simultaneous audio transfers must be between 1 and 8"
        }
    }
}

@Serializable
enum class RemoteAccessLevel {
    PLAYBACK_ONLY,
    LIBRARY,
    LIBRARY_AND_PLAYLISTS,
    FULL_CONTROL,
    CUSTOM,
}

@Serializable
enum class RemotePermission {
    PLAYBACK_CONTROL,
    QUEUE_EDIT,
    LIBRARY_BROWSE,
    PLAYLIST_EDIT,
    FAVOURITES_EDIT,
    METADATA_EDIT,
    FILE_ACTIONS,
    DOWNLOADS,
    LISTENING_HISTORY,
    DIAGNOSTICS,
    SETTINGS_CHANGE,
    AUDIO_STREAM,
    AUDIO_DOWNLOAD,
}

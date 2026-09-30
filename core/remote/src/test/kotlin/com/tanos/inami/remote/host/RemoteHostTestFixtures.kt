package com.tanos.inami.remote.host

import com.tanos.inami.model.RemoteAccessLevel
import com.tanos.inami.model.RemotePermission
import com.tanos.inami.model.RemoteSharingSettings
import com.tanos.inami.remote.protocol.RemoteCapabilities

internal object RemoteHostTestFixtures {
    val FULL_PLATFORM = RemoteCapabilities(
        playback = true,
        queueEditing = true,
        libraryBrowsing = true,
        playlistBrowsing = true,
        playlistEditing = true,
        favoritesEditing = true,
        metadata = true,
        metadataEditing = true,
        downloads = true,
        fileActions = true,
        history = true,
        lyrics = true,
        artwork = true,
        diagnostics = true,
        volume = true,
    )

    fun access(
        level: RemoteAccessLevel,
        sharing: RemoteSharingSettings = RemoteSharingSettings(),
        customGrants: Set<RemotePermission> = emptySet(),
        platform: RemoteCapabilities = FULL_PLATFORM,
    ): RemoteEffectiveAccess = RemoteAccessPolicy.resolve(level, customGrants, sharing, platform)
}

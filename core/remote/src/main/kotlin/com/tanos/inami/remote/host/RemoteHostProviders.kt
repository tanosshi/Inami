package com.tanos.inami.remote.host

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.remote.protocol.RemoteProviderDto
import com.tanos.inami.remote.protocol.RemoteProviderKind

/**
 * The online lookups a device's own settings turn on, as other devices may see them (G07). Only names, kinds and
 * whether each is on: a custom provider's address, headers and templates never leave this device.
 */
fun AppSettings.remoteProviders(): List<RemoteProviderDto> = buildList {
    // Offline mode turns every online lookup off.
    val online = !networking.offlineMode
    fun add(name: String, kind: RemoteProviderKind, enabled: Boolean) {
        val clean = name.filterNot(Char::isISOControl).trim().take(64)
        if (clean.isNotEmpty()) add(RemoteProviderDto(clean, kind, online && enabled))
    }
    add("YouTube", RemoteProviderKind.STREAMING, streamingEnabled)
    add("SoundCloud", RemoteProviderKind.STREAMING, soundCloudSearchEnabled)
    add("Soulseek", RemoteProviderKind.STREAMING, soulseekSearchEnabled)
    add("Online lyrics", RemoteProviderKind.LYRICS, lyricsSource == LyricsSource.PREFER_ONLINE || lyricsSource == LyricsSource.PREFER_LOCAL)
    translationProviderOrder.forEach { provider ->
        add(provider.label, RemoteProviderKind.TRANSLATION, networking.translationsEnabled && provider in translationProvidersEnabled)
    }
    customMetadataProviders.forEach { provider -> add(provider.name, RemoteProviderKind.METADATA, true) }
    add("Last.fm", RemoteProviderKind.SCROBBLING, scrobblingEnabled)
}

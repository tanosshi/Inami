package com.tanos.inami.feature.shell.settings

import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.ProviderEnvironment
import kotlinx.serialization.Serializable

@Serializable
enum class SettingsCategory(
    val title: String,
    val description: String,
) {
    THEME(
        title = "Theme",
        description = "Colours, accents and album themes",
    ),
    PERSONALIZATION(
        title = "Personalization",
        description = "Fonts, shapes, library tabs, motion and haptics",
    ),
    HOME(
        title = "Home",
        description = "Sections and suggestions",
    ),
    WIDGETS(
        title = "Widgets",
        description = "Music widgets for your home screen",
    ),
    PLAYBACK(
        title = "Playback",
        description = "Equalizer, timers, transitions and volume",
    ),
    PLAYER(
        title = "Player",
        description = "Now-playing layout, notification and gestures",
    ),
    LYRICS(
        title = "Lyrics",
        description = "Look, timing, sources and floating lyrics",
    ),
    NOTIFICATIONS(
        title = "Notifications",
        description = "Status bar icon and player buttons",
    ),
    EXTERNAL_AUDIO(
        title = "External Audio",
        description = "Bluetooth, DACs, Dolby Atmos and bit-perfect playback",
    ),
    AMBIENCE(
        title = "Ambience",
        description = "Background sounds",
    ),
    HEAD_GESTURES(
        title = "Head gestures",
        description = "Nod or tilt with Galaxy Buds to control music",
    ),
    DEVICE_CAPABILITIES(
        title = "Device capabilities",
        description = "Formats, outputs and hi-res readiness",
    ),
    LIBRARY(
        title = "Library",
        description = "Folders, duplicates and layout",
    ),
    PLAYLISTS(
        title = "Playlists",
        description = "Look and auto playlists",
    ),
    METADATA(
        title = "Metadata",
        description = "Enrichment and tags",
    ),
    SEARCH(
        title = "Search",
        description = "Online results",
    ),
    PLUGINS(
        title = "Plugins",
        description = "Extra sources and themes",
    ),
    PROVIDERS(
        title = "Providers",
        description = "Streaming sources and fallbacks",
    ),
    YOUTUBE_MUSIC(
        title = "YouTube Music",
        description = "Account, autoplay and downloads",
    ),
    CROSS_SYNCING(
        title = "Cross-syncing",
        description = "Keep local and YouTube Music playlists in step",
    ),
    LAST_FM(
        title = "Last.fm",
        description = "Scrobbling, history and profile",
    ),
    TRANSLATION(
        title = "Translation",
        description = "Engines, language and auto-translate",
    ),
    NETWORKING(
        title = "Networking",
        description = "Offline mode and background data",
    ),
    DOWNLOADS(
        title = "Downloads",
        description = "Source, folder and concurrency",
    ),
    REMOTE(
        title = "Remote",
        description = "Control other Inami devices or let them control this one",
    ),
    STORAGE(
        title = "Storage",
        description = "Inami's footprint, caches and forgotten tracks",
    ),
    BACKUP_SYNC(
        title = "Backup & sync",
        description = "Backup, restore and login transfer",
    ),
    RECYCLING_BIN(
        title = "Recycling bin",
        description = "Deleted songs",
    ),
    METADATA_PROGRESS(
        title = "Enrichment progress",
        description = "Status of artwork, lyrics and metadata updates",
    ),
    DIAGNOSTICS(
        title = "Diagnostics",
        description = "Inspectors, telemetry and logs",
    ),
    ABOUT(
        title = "About",
        description = "Version, DAC driver, updates and source code",
    ),
    ;

    companion object {
        private val byTitle = entries.associateBy(SettingsCategory::title)

        fun fromTitle(title: String): SettingsCategory? = byTitle[title]
    }
}

/** Online categories only exist when a provider in this build can use them; the play build hides them all. */
fun SettingsCategory.isAvailable(providers: ProviderEnvironment): Boolean = when (this) {
    SettingsCategory.SEARCH -> providers.supports(ProviderCapability.SEARCH)
    SettingsCategory.YOUTUBE_MUSIC -> providers.has(ProviderIds.YOUTUBE)
    SettingsCategory.PROVIDERS -> providers.hasProviders
    SettingsCategory.CROSS_SYNCING -> providers.supports(ProviderCapability.CROSS_SYNC)
    SettingsCategory.DOWNLOADS -> providers.supports(ProviderCapability.DOWNLOAD)
    else -> true
}

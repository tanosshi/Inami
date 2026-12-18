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
    PERSONALIZATION(
        title = "Look & feel",
        description = "Colours, fonts, shapes, motion and haptics",
    ),
    NAVIGATION(
        title = "Navigation",
        description = "Tabs, bottom bar and mini player",
    ),
    HOME(
        title = "Home",
        description = "Sections and suggestions",
    ),
    WIDGETS(
        title = "Widgets",
        description = "Music widgets for your home screen",
    ),
    NOTIFICATIONS(
        title = "Notifications",
        description = "Status bar icon and notification buttons",
    ),
    PLAYBACK(
        title = "Playback",
        description = "Equalizer, transitions, shuffle and sleep timer",
    ),
    PLAYER(
        title = "Player",
        description = "Now-playing look, gestures and like button",
    ),
    LYRICS(
        title = "Lyrics",
        description = "Look, timing, sources and translation",
    ),
    AMBIENCE(
        title = "Ambience",
        description = "Background sounds",
    ),
    EXTERNAL_AUDIO(
        title = "Audio output",
        description = "Bluetooth, DACs, Dolby Atmos and bit-perfect playback",
    ),
    LIBRARY(
        title = "Library",
        description = "Folders, duplicates, playlists and cleanup",
    ),
    COLLECTIONS(
        title = "Collections",
        description = "Album, artist and playlist page layouts",
    ),
    METADATA(
        title = "Metadata",
        description = "Song info, tags and plugins",
    ),
    STORAGE(
        title = "Storage",
        description = "Footprint, caches and deleted songs",
    ),
    PROVIDERS(
        title = "Music sources",
        description = "Streaming sources, search and fallbacks",
    ),
    YOUTUBE_MUSIC(
        title = "YouTube Music",
        description = "Account, playlists and recommendations",
    ),
    SOULSEEK(
        title = "Soulseek",
        description = "Sharing, shared songs, messages and rooms",
    ),
    DOWNLOADS(
        title = "Downloads",
        description = "Folder, source and automatic downloads",
    ),
    LAST_FM(
        title = "Last.fm",
        description = "Scrobbling, history and profile",
    ),
    DISCORD(
        title = "Discord",
        description = "Show what you're listening to on your profile",
    ),
    NETWORKING(
        title = "Data & offline",
        description = "Offline mode, comments and preloading",
    ),
    BACKUP_SYNC(
        title = "Backup & sync",
        description = "Backup, restore and login transfer",
    ),
    REMOTE(
        title = "Remote",
        description = "Control other Inami devices or let them control this one",
    ),
    DIAGNOSTICS(
        title = "Diagnostics",
        description = "Inspectors, telemetry and logs",
    ),
    ABOUT(
        title = "About",
        description = "Version, setup guide, updates and source code",
    ),
    TRANSLATION(
        title = "Translation",
        description = "Engines, language and auto-translate",
    ),
    CROSS_SYNCING(
        title = "Playlist sync",
        description = "Keep local and YouTube Music playlists in step",
    ),
    HEAD_GESTURES(
        title = "Head gestures",
        description = "Nod or tilt with Galaxy Buds to control music",
    ),
    DEVICE_CAPABILITIES(
        title = "Device capabilities",
        description = "Formats, outputs and hi-res readiness",
    ),
    PLUGINS(
        title = "Plugins",
        description = "Extra sources and themes",
    ),
    METADATA_PROGRESS(
        title = "Enrichment progress",
        description = "Status of artwork, lyrics and metadata updates",
    ),
    ;

    companion object {
        private val byTitle = entries.associateBy(SettingsCategory::title)

        fun fromTitle(title: String): SettingsCategory? = byTitle[title] ?: SettingsCategoryAliases.byTitle[title]

        fun fromName(name: String): SettingsCategory? =
            entries.firstOrNull { it.name == name } ?: SettingsCategoryAliases.byName[name]
    }
}

internal object SettingsCategoryAliases {
    val byName: Map<String, SettingsCategory> = mapOf(
        "THEME" to SettingsCategory.PERSONALIZATION,
        "PLAYLISTS" to SettingsCategory.LIBRARY,
        "RECYCLING_BIN" to SettingsCategory.STORAGE,
        "SEARCH" to SettingsCategory.PROVIDERS,
    )

    val byTitle: Map<String, SettingsCategory> = mapOf(
        "Theme" to SettingsCategory.PERSONALIZATION,
        "Personalization" to SettingsCategory.PERSONALIZATION,
        "External Audio" to SettingsCategory.EXTERNAL_AUDIO,
        "Playlists" to SettingsCategory.LIBRARY,
        "Recycling bin" to SettingsCategory.STORAGE,
        "Search" to SettingsCategory.PROVIDERS,
        "Providers" to SettingsCategory.PROVIDERS,
        "Networking" to SettingsCategory.NETWORKING,
        "Cross-syncing" to SettingsCategory.CROSS_SYNCING,
    )
}

fun SettingsCategory.isAvailable(providers: ProviderEnvironment): Boolean = when (this) {
    SettingsCategory.YOUTUBE_MUSIC -> providers.has(ProviderIds.YOUTUBE)
    SettingsCategory.SOULSEEK -> providers.has(ProviderIds.SOULSEEK)
    SettingsCategory.PROVIDERS -> providers.hasProviders
    SettingsCategory.CROSS_SYNCING -> providers.supports(ProviderCapability.CROSS_SYNC)
    SettingsCategory.DOWNLOADS -> providers.supports(ProviderCapability.DOWNLOAD)
    else -> true
}

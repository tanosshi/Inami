package com.tanos.inami.feature.shell.settings

import com.tanos.inami.model.OnlineService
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
    COLLECTIONS(
        title = "Collections",
        description = "Album, artist and playlist page layouts",
    ),
    WIDGETS(
        title = "Widgets",
        description = "Music widgets for your home screen",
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
    TRANSLATION(
        title = "Translation",
        description = "Lyrics and comments, engines and language",
    ),
    EXTERNAL_AUDIO(
        title = "Audio output",
        description = "Bluetooth, DACs, Dolby Atmos and bit-perfect playback",
    ),
    AMBIENCE(
        title = "Ambience",
        description = "Background sounds",
    ),
    LIBRARY(
        title = "Library",
        description = "Folders, duplicates, playlists and cleanup",
    ),
    DOWNLOADS(
        title = "Downloads",
        description = "Folder, source and automatic downloads",
    ),
    METADATA(
        title = "Song info",
        description = "Covers, lyrics, genres and where they come from",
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
    SPOTIFY(
        title = "Spotify",
        description = "Account and playlists",
    ),
    SOULSEEK(
        title = "Soulseek",
        description = "Account, sharing, messages and rooms",
    ),
    LAST_FM(
        title = "Last.fm",
        description = "Scrobbling, history and profile",
    ),
    DISCORD(
        title = "Discord",
        description = "Show what you're listening to on your profile",
    ),
    NOTIFICATIONS(
        title = "Notifications",
        description = "Status bar icon and notification buttons",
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
    CROSS_SYNCING(
        title = "Playlist sync",
        description = "Keep playlists here and in your accounts in step",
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
        "METADATA_PROGRESS" to SettingsCategory.METADATA,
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
        "Metadata" to SettingsCategory.METADATA,
        "Enrichment progress" to SettingsCategory.METADATA,
    )
}

fun SettingsCategory.isAvailable(providers: ProviderEnvironment): Boolean = when (this) {
    SettingsCategory.YOUTUBE_MUSIC -> providers.has(ProviderIds.YOUTUBE)
    SettingsCategory.SPOTIFY -> providers.has(ProviderIds.SPOTIFY)
    SettingsCategory.SOULSEEK -> providers.has(ProviderIds.SOULSEEK)
    SettingsCategory.PROVIDERS -> providers.hasProviders
    SettingsCategory.CROSS_SYNCING -> providers.supports(ProviderCapability.CROSS_SYNC)
    SettingsCategory.DOWNLOADS -> providers.supports(ProviderCapability.DOWNLOAD)
    else -> true
}

val OnlineService.settingsCategory: SettingsCategory
    get() = when (this) {
        OnlineService.YOUTUBE_MUSIC -> SettingsCategory.YOUTUBE_MUSIC
        OnlineService.SPOTIFY -> SettingsCategory.SPOTIFY
    }

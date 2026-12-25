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
    EXPLORE(
        title = "Explore Inami",
        description = "Everything it can do, and the setup guide",
    ),
    LIBRARY(
        title = "Library",
        description = "Folders, duplicates, playlists and habits",
    ),
    METADATA(
        title = "Song info",
        description = "Covers, lyrics, genres and where they come from",
    ),
    DOWNLOADS(
        title = "Downloads",
        description = "Folder, source and automatic downloads",
    ),
    STORAGE(
        title = "Storage",
        description = "Footprint, caches and deleted songs",
    ),
    PLAYBACK(
        title = "Playback",
        description = "Equalizer, transitions, shuffle and sleep timer",
    ),
    EXTERNAL_AUDIO(
        title = "Audio output",
        description = "Bluetooth, DACs, Dolby Atmos and bit-perfect playback",
    ),
    HEAD_GESTURES(
        title = "Head gestures",
        description = "Nod or tilt with Galaxy Buds to control music",
    ),
    AMBIENCE(
        title = "Ambience",
        description = "Background sounds",
    ),
    PERSONALIZATION(
        title = "Look & feel",
        description = "Colours, fonts, shapes, motion and haptics",
    ),
    HOME(
        title = "Home & tabs",
        description = "Home sections, tabs and how lists look",
    ),
    PLAYER(
        title = "Player",
        description = "Now-playing look, mini player, gestures and like button",
    ),
    LYRICS(
        title = "Lyrics",
        description = "Look, timing, sources and translation",
    ),
    WIDGETS(
        title = "Widgets",
        description = "Music widgets for your home screen",
    ),
    PROVIDERS(
        title = "Accounts & sources",
        description = "Services you connect and what you share",
    ),
    REMOTE(
        title = "Remote",
        description = "Control other Inami devices or let them control this one",
    ),
    NOTIFICATIONS(
        title = "Notifications",
        description = "What you hear about, player buttons and running tasks",
    ),
    NETWORKING(
        title = "Data & offline",
        description = "Offline mode, data saver and preloading",
    ),
    BACKUP_SYNC(
        title = "Backup & import",
        description = "Backups, sign-ins and playlists from other apps",
    ),
    DIAGNOSTICS(
        title = "Help & diagnostics",
        description = "Report a problem, logs and listening stats",
    ),
    ABOUT(
        title = "About",
        description = "Version, updates and source code",
    ),

    // From here on: pages another page leads to, without a row in the directory.
    TRANSLATION(
        title = "Translation",
        description = "What gets translated, by whom and into which language",
    ),
    YOUTUBE_MUSIC(
        title = "YouTube",
        description = "Account, search results and playback",
    ),
    SPOTIFY(
        title = "Spotify",
        description = "Account and playlists",
    ),
    SOULSEEK(
        title = "Soulseek",
        description = "Account, sharing, messages and rooms",
    ),
    TAILDRIVE(
        title = "Taildrive",
        description = "Music shared by your other devices over Tailscale",
    ),
    LAST_FM(
        title = "Last.fm",
        description = "Scrobbling, history and profile",
    ),
    DISCORD(
        title = "Discord",
        description = "Show what you're listening to on your profile",
    ),
    FALLBACKS(
        title = "If a song won't play",
        description = "Other places to look, and what happens after that",
    ),
    CROSS_SYNCING(
        title = "Playlist sync",
        description = "Keep playlists here and in your accounts in step",
    ),
    DEVICE_CAPABILITIES(
        title = "Device capabilities",
        description = "Formats, outputs and hi-res readiness",
    ),
    PLUGINS(
        title = "Plugins",
        description = "Extra sources and themes",
    ),
    ADAPTIVE(
        title = "Adapts to you",
        description = "What Inami changed by itself, and what it suggests",
    ),
    ;

    /** Pages with a top bar and scrolling of their own, which the settings frame would only double. */
    internal val hasOwnFrame: Boolean get() = this == STORAGE || this == WIDGETS

    companion object {
        private val byTitle = entries.associateBy(SettingsCategory::title)

        fun fromTitle(title: String): SettingsCategory? = byTitle[title] ?: SettingsCategoryAliases.byTitle[title]

        fun fromName(name: String): SettingsCategory? =
            entries.firstOrNull { it.name == name } ?: SettingsCategoryAliases.byName[name]
    }
}

/** Names and titles of pages that were renamed or merged. Saved places, links and habits still use them. */
internal object SettingsCategoryAliases {
    val byName: Map<String, SettingsCategory> = mapOf(
        "THEME" to SettingsCategory.PERSONALIZATION,
        "PLAYLISTS" to SettingsCategory.LIBRARY,
        "RECYCLING_BIN" to SettingsCategory.STORAGE,
        "SEARCH" to SettingsCategory.PROVIDERS,
        "METADATA_PROGRESS" to SettingsCategory.METADATA,
        "NAVIGATION" to SettingsCategory.HOME,
        "COLLECTIONS" to SettingsCategory.HOME,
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
        "Home" to SettingsCategory.HOME,
        "Navigation" to SettingsCategory.HOME,
        "Collections" to SettingsCategory.HOME,
        "Music sources" to SettingsCategory.PROVIDERS,
        "YouTube Music" to SettingsCategory.YOUTUBE_MUSIC,
        "Backup & sync" to SettingsCategory.BACKUP_SYNC,
        "Diagnostics" to SettingsCategory.DIAGNOSTICS,
    )
}

fun SettingsCategory.isAvailable(providers: ProviderEnvironment): Boolean = when (this) {
    SettingsCategory.YOUTUBE_MUSIC -> providers.has(ProviderIds.YOUTUBE)
    SettingsCategory.SPOTIFY -> providers.has(ProviderIds.SPOTIFY)
    SettingsCategory.SOULSEEK -> providers.has(ProviderIds.SOULSEEK)
    SettingsCategory.FALLBACKS -> providers.supports(ProviderCapability.STREAM)
    SettingsCategory.CROSS_SYNCING -> providers.supports(ProviderCapability.CROSS_SYNC)
    SettingsCategory.DOWNLOADS -> providers.supports(ProviderCapability.DOWNLOAD)
    else -> true
}

val OnlineService.settingsCategory: SettingsCategory
    get() = when (this) {
        OnlineService.YOUTUBE_MUSIC -> SettingsCategory.YOUTUBE_MUSIC
        OnlineService.SPOTIFY -> SettingsCategory.SPOTIFY
    }

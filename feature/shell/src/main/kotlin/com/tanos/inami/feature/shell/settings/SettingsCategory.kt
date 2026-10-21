package com.tanos.inami.feature.shell.settings

import kotlinx.serialization.Serializable

@Serializable
enum class SettingsCategory(
    val title: String,
    val description: String,
) {
    THEME(
        title = "Theme",
        description = "Colour modes, presets, accents and album-based themes",
    ),
    PERSONALIZATION(
        title = "Personalization",
        description = "Fonts, shapes, library tabs, motion and haptics",
    ),
    HOME(
        title = "Home",
        description = "Choose, order and preview the sections on Home",
    ),
    WIDGETS(
        title = "Widgets",
        description = "Music widgets for your home screen",
    ),
    PLAYBACK(
        title = "Playback",
        description = "Equalizer, timers, transitions and volume",
    ),
    AMBIENCE(
        title = "Ambience",
        description = "Rain, ocean, stream and noise to play alone or under music",
    ),
    EXTERNAL_AUDIO(
        title = "External Audio",
        description = "Bluetooth, DACs, Dolby Atmos and bit-perfect playback",
    ),
    HEAD_GESTURES(
        title = "Head gestures",
        description = "Nod or tilt with Galaxy Buds to control music",
    ),
    PLAYER(
        title = "Player",
        description = "Now-playing layout, notification and gestures",
    ),
    LYRICS(
        title = "Lyrics",
        description = "Lyrics look, timing, sources, search and floating lyrics",
    ),
    LIBRARY(
        title = "Library",
        description = "Music folders, Taildrive, cleanup tools, duplicates and listening habits",
    ),
    METADATA(
        title = "Metadata",
        description = "Filtering, enrichment and writing tags to files",
    ),
    SEARCH(
        title = "Search",
        description = "Online results, strict matching and artist matches",
    ),
    YOUTUBE_MUSIC(
        title = "YouTube Music",
        description = "Account, recommendations and offline library downloads",
    ),
    LAST_FM(
        title = "Last.fm",
        description = "Account history, recommendations, scrobbling and profile sync",
    ),
    TRANSLATION(
        title = "Translation",
        description = "Translation providers, language, automation and saving",
    ),
    PLAYLISTS(
        title = "Playlists",
        description = "Choose how songs are identified in playlists",
    ),
    PROVIDERS(
        title = "Providers",
        description = "Online discovery, streaming engines and provider accounts",
    ),
    NETWORKING(
        title = "Networking",
        description = "Offline mode, background fetching, translations and preloading",
    ),
    REMOTE(
        title = "Remote",
        description = "Control other Inami devices or let them control this one",
    ),
    CROSS_SYNCING(
        title = "Cross-syncing",
        description = "Keep local and YouTube Music playlists in step",
    ),
    DOWNLOADS(
        title = "Downloads",
        description = "Sources, storage, concurrency and automatic downloads",
    ),
    BACKUP_SYNC(
        title = "Backup & sync",
        description = "Export and restore settings, playlists and library data",
    ),
    RECYCLING_BIN(
        title = "Recycling bin",
        description = "Review deleted songs and choose how long they are kept",
    ),
    METADATA_PROGRESS(
        title = "Enrichment progress",
        description = "Status of artwork, lyrics and metadata updates",
    ),
    ADVANCED(
        title = "Advanced",
        description = "Resolver tuning and telemetry collection",
    ),
    DIAGNOSTICS(
        title = "Diagnostics",
        description = "Inspect metadata, recommendations, telemetry and logs",
    ),
    ;

    companion object {
        private val byTitle = entries.associateBy(SettingsCategory::title)

        fun fromTitle(title: String): SettingsCategory? = byTitle[title]
    }
}

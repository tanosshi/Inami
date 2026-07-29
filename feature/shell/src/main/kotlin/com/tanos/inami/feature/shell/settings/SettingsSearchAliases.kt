package com.tanos.inami.feature.shell.settings

/**
 * Hidden intent phrases for settings search. These are never rendered in the UI.
 */
internal val settingsSearchAliases: Map<SettingsSearchId, List<String>> = mapOf(
    SettingsSearchId.CUSTOMIZE_ENRICHER to listOf(
        "fix missing cover art album artwork lyrics tags metadata providers song information",
        "choose sources for automatic music information",
    ),
    SettingsSearchId.YOUTUBE_ENGINE to listOf(
        "online music video playback ytm newpipe stream songs internet provider",
        "turn on youtube search",
    ),
    SettingsSearchId.STREAMING_ENGINE to listOf(
        "yt dlp updater online playback backend downloader version repair",
        "update streaming dependency",
    ),
    SettingsSearchId.DOWNLOAD_SOURCE to listOf(
        "preferred provider lossless soulseek youtube music save online song",
        "where downloads come from",
    ),
    SettingsSearchId.DYNAMIC_COLOR to listOf(
        "wallpaper colors material you system accent palette android",
        "match phone colors",
    ),
    SettingsSearchId.AMOLED_DARK to listOf(
        "oled battery black background night theme dark screen",
        "pure black mode",
    ),
    SettingsSearchId.SYNC_THEME_TO_ALBUM to listOf(
        "artwork adaptive colors now playing palette accent",
        "match player colors to cover",
    ),
    SettingsSearchId.UI_PRESETS to listOf(
        "interface appearance navigation layout spotify youtube samsung design",
        "change how app looks",
    ),
    SettingsSearchId.EXPRESSIVE_VIBRATIONS to listOf(
        "haptics vibration touch feedback buzz tactile",
        "phone vibrates on tap",
    ),
    SettingsSearchId.GAPLESS_PLAYBACK to listOf(
        "remove silence between tracks seamless albums continuous queue",
        "no pause between songs",
    ),
    SettingsSearchId.CROSSFADE to listOf(
        "blend overlap transition between songs fade music",
        "smooth song change",
    ),
    SettingsSearchId.VOLUME_NORMALIZING to listOf(
        "consistent loudness replay gain quiet loud tracks audio level",
        "songs same volume",
    ),
    SettingsSearchId.PLAYER_LOOK to listOf(
        "now playing controls buttons lyrics layout progress artwork",
        "customize music player",
    ),
    SettingsSearchId.MINIMAL_QUICK_FILTER to listOf(
        "clean artist names remove ep single suffix corrupted metadata",
        "simplify library labels",
    ),
    SettingsSearchId.AUTO_ENRICH_METADATA to listOf(
        "automatically fetch missing cover lyrics tags after scan",
        "repair song information",
    ),
    SettingsSearchId.STRICT_SEARCH to listOf(
        "accurate exact online results fewer unrelated matches",
        "tighten youtube query",
    ),
    SettingsSearchId.ENSURE_MUSIC_RESULTS to listOf(
        "hide videos only songs filter youtube categories",
        "music only results",
    ),
    SettingsSearchId.SEARCH_BY_LYRICS to listOf(
        "find song from words line verse text cached lyrics",
        "forgot song title",
    ),
    SettingsSearchId.SOUNDCLOUD to listOf(
        "cloud audio online indie provider search stream",
        "sound cloud songs",
    ),
    SettingsSearchId.SOULSEEK to listOf(
        "peer to peer p2p lossless flac download provider account",
        "download music from users",
    ),
    SettingsSearchId.DOWNLOAD_RESOLVED_SONGS to listOf(
        "save temporary online tracks import streaming songs local library",
        "keep resolved music offline",
    ),
    SettingsSearchId.DOWNLOAD_FOLDER to listOf(
        "storage location directory path sd card where files saved",
        "music save location",
    ),
    SettingsSearchId.EXTRA_SEARCH_INFORMATION to listOf(
        "debug resolution playback status details online results",
        "show search diagnostics",
    ),
    SettingsSearchId.TELEMETRY to listOf(
        "private local analytics listening history statistics privacy data collection",
        "usage tracking on device",
    ),
)

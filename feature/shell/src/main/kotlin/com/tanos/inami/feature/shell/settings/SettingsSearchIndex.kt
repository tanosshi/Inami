package com.tanos.inami.feature.shell.settings

import com.tanos.inami.feature.shell.settings.backup.CREATE_BACKUP_TITLE
import com.tanos.inami.feature.shell.settings.data.DATA_SAVER_TITLE
import com.tanos.inami.feature.shell.settings.downloads.IMPORTED_PLAYLISTS_TITLE
import com.tanos.inami.feature.shell.settings.look.COLOURS_FROM_TITLE
import com.tanos.inami.feature.shell.settings.look.COVER_TINT_TITLE
import com.tanos.inami.feature.shell.settings.lyrics.FAST_LYRICS_SEARCH_TITLE
import com.tanos.inami.feature.shell.settings.playback.TRANSITION_TITLE
import com.tanos.inami.feature.shell.settings.translation.ASK_OTHERS_TITLE
import com.tanos.inami.feature.shell.settings.translation.TRANSLATORS_TITLE
import com.tanos.inami.provider.ui.ProviderEnvironment

internal enum class SettingsSearchId {
    CUSTOMIZE_ENRICHER,
    LIKE_DOWNLOADS,
    LIKE_LASTFM_LOVE,
    YOUTUBE_ENGINE,
    STREAMING_ENGINE,
    DOWNLOAD_SOURCE,
    THEME_MODE,
    ACCENT_COLOR,
    DYNAMIC_COLOR,
    AMOLED_DARK,
    SYNC_THEME_TO_ALBUM,
    COVER_TINTED_BACKGROUNDS,
    EXPRESSIVE_VIBRATIONS,
    EQUALIZER,
    EXTERNAL_AUDIO,
    GAPLESS_PLAYBACK,
    SMART_SHUFFLE,
    CROSSFADE,
    VOLUME_NORMALIZING,
    SKIP_SILENCE,
    SOUND_PLAYLISTS,
    PLAYER_LOOK,
    NOTIFICATION_ICON,
    NOTIFICATION_BUTTONS,
    HOME_SCREEN_WIDGETS,
    MINIMAL_QUICK_FILTER,
    AUTO_ENRICH_METADATA,
    STRICT_SEARCH,
    YOUTUBE_DNS,
    ENSURE_MUSIC_RESULTS,
    SEARCH_BY_LYRICS,
    SOUNDCLOUD,
    SOULSEEK,
    SOULSEEK_SEARCH_RESULTS,
    SOULSEEK_STREAMING,
    SOULSEEK_PAGE,
    SOULSEEK_SHARING,
    SOULSEEK_SHARED_SONGS,
    SOULSEEK_MESSAGES,
    SOULSEEK_BLOCK_BOTS,
    SOULSEEK_AUTO_PRIORITIZER,
    SOULSEEK_STAY_ONLINE,
    DOWNLOAD_RESOLVED_SONGS,
    DOWNLOAD_WIFI_ONLY,
    DOWNLOAD_FOLDER,
    EXTRA_SEARCH_INFORMATION,
    FLOATING_LYRICS,
    AUTOMATIC_SLEEP_TIMER,
    REMOVE_DUPLICATES,
    PROCESS_LYRICS,
    WORD_SYNCED_LYRICS,
    PREDICTIVE_WORD_LYRICS,
    AUTO_ENRICH_ONLINE_ONLY,
    PRE_INDEX_LYRICS,
    PLAYLIST_COVERS,
    DEEZER_ARTIST_SEARCH,
    FIND_MISSING_ALBUM_SONGS,
    AUTOPLAY_ONLINE_RECOMMENDATIONS,
    FRESH_MIX_SUGGESTIONS,
    AUTO_DOWNLOAD_PLAYLISTS,
    AUTO_DOWNLOAD_LIKED,
    LASTFM_RECOMMENDATIONS,
    LASTFM_SCROBBLING,
    REPLACE_SETTINGS_WITH_PROFILE,
    OFFLINE_MODE,
    DATA_SAVER,
    LASTFM_TRACKING,
    AUTOMATIC_COMMENT_FETCH,
    COMMENT_PROFILE_PICTURES,
    ONLINE_TRANSLATIONS,
    SINGLE_TRANSLATION_ENGINE,
    AUTO_TRANSLATE_LYRICS,
    ONLINE_SONG_PRELOADING,
    TELEMETRY,
    ADAPTIVE,
    CHECK_FOR_UPDATES,
    SOURCE_CODE,
    REMOTE_CONTROL_DEVICES,
    REMOTE_RECONNECT,
    REMOTE_ACCESS,
    REMOTE_PAIRED_DEVICES,
    REMOTE_PLAY_HERE,
    REMOTE_SAVED_SONGS,
    REMOTE_ONLINE_MATCHES,
    REMOTE_REPORT_PLAYS,
    REMOTE_SHARING,
    REMOTE_AUDIO_SHARING,
    REMOTE_REQUIRE_APPROVAL,
    VISIONOS_FALLBACK,
    USE_FALLBACKS,
    YOUTUBE_MUSIC_SEARCH_FALLBACK,
    SOUNDCLOUD_FALLBACK,
    INVIDIOUS_FALLBACK,
    YOUTUBE_FALLBACK_FOR_SOUNDCLOUD,
    SKIP_UNPLAYABLE,
    USUALLY_PLAYED_NOW,
    AMBIENCE,
    AMBIENCE_WITH_MEDIA,
    AMBIENCE_STOP_WHEN_LOCKED,
    AMBIENCE_QUICK_SETTINGS,
    AMBIENCE_MEDIA_CARD,
    HEAD_GESTURES,
    HEAD_GESTURE_RESYNC,
    HEAD_GESTURE_DIAGNOSTICS,
    HEAD_GESTURE_SENSITIVITY,
    HEAD_GESTURE_PRESETS,
    DEVICE_CAPABILITIES,
    STORAGE_SENSE,
    FORGOTTEN_TRACKS,
    LYRICS_LOOK,
    LYRICS_TIMING_OFFSET,
    LYRICS_LOOSE_FILE_MATCHING,
    TAILDRIVE,
    PLAYLIST_PAGE_STYLE,
    LIBRARY_TAB_LAYOUT,
    ARTIST_GRID_SHAPE,
    NAVIGATION_LAYOUT,
    BOTTOM_BAR_STYLE,
    SETUP_GUIDE,
    DISCORD_STATUS,
    MUSIC_INSIGHT,
}

internal data class SettingsSearchEntry(
    val id: SettingsSearchId?,
    val category: SettingsCategory,
    val title: String,
    val description: String,
    val aliases: List<String> = emptyList(),
    val requires: ((ProviderEnvironment) -> Boolean)? = null,
    /** Title of the row to open at, for a choice inside a row and for rows that only show now and then. */
    val target: String = title,
) {
    /** Names the entry in navigation keys, so it has to stay the same between app versions. */
    val key: String get() = id?.name ?: "${category.name}/$title"
}

/** What the button of a result does, besides opening the page where it shows. */
internal enum class SettingsSearchAction(val label: String) {
    ENRICH("Enrich"),
    BACK_UP("Back up"),
}

internal val SettingsSearchEntry.action: SettingsSearchAction?
    get() = when {
        id == SettingsSearchId.CUSTOMIZE_ENRICHER -> SettingsSearchAction.ENRICH
        category == SettingsCategory.BACKUP_SYNC && title == CREATE_BACKUP_TITLE -> SettingsSearchAction.BACK_UP
        else -> null
    }

private val namedSettingsEntries = listOf(
    SettingsSearchEntry(
        SettingsSearchId.CUSTOMIZE_ENRICHER,
        SettingsCategory.METADATA,
        "Enrich your songs",
        "Fill in missing covers, lyrics, genres and artist photos.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.YOUTUBE_ENGINE,
        SettingsCategory.YOUTUBE_MUSIC,
        "YouTube",
        "Search, streaming and downloads from YouTube and YouTube Music.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.STREAMING_ENGINE,
        SettingsCategory.YOUTUBE_MUSIC,
        "YouTube toolkit",
        "Downloads, playlist imports and backup playback. Updates itself when YouTube breaks it.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.DOWNLOAD_SOURCE,
        SettingsCategory.DOWNLOADS,
        "Download source",
        "Choose which enabled provider supplies online tracks when downloading.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.THEME_MODE,
        SettingsCategory.PERSONALIZATION,
        ThemeModeSearchTitle,
        "Follow the system, or always use light or dark surfaces.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.ACCENT_COLOR,
        SettingsCategory.PERSONALIZATION,
        AccentColorSearchTitle,
        "Pick a palette preset or build one from a custom color.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.DYNAMIC_COLOR,
        SettingsCategory.PERSONALIZATION,
        "Colours from your wallpaper",
        "Inami matches the rest of your phone. Needs Android 12.",
        target = COLOURS_FROM_TITLE,
    ),
    SettingsSearchEntry(
        SettingsSearchId.AMOLED_DARK,
        SettingsCategory.PERSONALIZATION,
        "AMOLED dark",
        "True black in dark mode.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SYNC_THEME_TO_ALBUM,
        SettingsCategory.PERSONALIZATION,
        "Colours from the album cover",
        "App colours follow the song that plays.",
        target = COLOURS_FROM_TITLE,
    ),
    SettingsSearchEntry(
        SettingsSearchId.COVER_TINTED_BACKGROUNDS,
        SettingsCategory.PERSONALIZATION,
        COVER_TINT_TITLE,
        "Backgrounds take a faint wash of the cover, in the app or the player too. Needs colours from the album cover.",
        target = COLOURS_FROM_TITLE,
    ),
    SettingsSearchEntry(
        SettingsSearchId.HOME_SCREEN_WIDGETS,
        SettingsCategory.WIDGETS,
        "Home screen widgets",
        "Design the music widgets you place on your home screen.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.EXPRESSIVE_VIBRATIONS,
        SettingsCategory.PERSONALIZATION,
        "Rich haptics",
        "Rich haptics on most taps.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.EQUALIZER,
        SettingsCategory.PLAYBACK,
        "Equalizer",
        "Parametric equalizer with presets.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.EXTERNAL_AUDIO,
        SettingsCategory.EXTERNAL_AUDIO,
        "USB DAC",
        "Bit-perfect USB DAC output with only the rates and DSD modes your DAC supports, Bluetooth and speaker sample-rate matching, Dolby Atmos, FFmpeg decoding and diagnostics.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.AMBIENCE,
        SettingsCategory.AMBIENCE,
        "Ambience",
        "Play rain, ocean, stream, or white, pink and brown noise on its own or quietly under your music.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.AMBIENCE_WITH_MEDIA,
        SettingsCategory.AMBIENCE,
        "Keep playing with media",
        "Play Ambience quieter under music and videos instead of pausing it.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.AMBIENCE_STOP_WHEN_LOCKED,
        SettingsCategory.AMBIENCE,
        "Stop when locked",
        "Turn Ambience off as soon as the screen goes dark.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.AMBIENCE_QUICK_SETTINGS,
        SettingsCategory.AMBIENCE,
        "Quick Settings tile",
        "Start Ambience from the notification shade with one tap.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.AMBIENCE_MEDIA_CARD,
        SettingsCategory.AMBIENCE,
        "Media card",
        "With no music playing, show Ambience controls like a song, or keep only a silent notification.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.HEAD_GESTURES,
        SettingsCategory.HEAD_GESTURES,
        "Head gestures",
        "Nod or tilt your head with Galaxy Buds to skip songs and control music.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.DEVICE_CAPABILITIES,
        SettingsCategory.DEVICE_CAPABILITIES,
        "Device capabilities",
        "Which formats this phone decodes, connected outputs, hi-res readiness and songs that can't play.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.STORAGE_SENSE,
        SettingsCategory.STORAGE,
        "Storage",
        "How much space Inami and your music take, and safe ways to clear caches.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.FORGOTTEN_TRACKS,
        SettingsCategory.STORAGE,
        "Forgotten tracks",
        "Songs nobody played, streamed or scrobbled for months, ready to keep, recycle or delete.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.HEAD_GESTURE_PRESETS,
        SettingsCategory.HEAD_GESTURES,
        "Your gestures",
        "Record your own head gestures, try them, add scans and choose what each does: skip, play, volume, Ambience and more.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.HEAD_GESTURE_SENSITIVITY,
        SettingsCategory.HEAD_GESTURES,
        "Sensitivity",
        "Choose how far you tilt or nod before a head gesture counts, from Relaxed to Precise.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.HEAD_GESTURE_RESYNC,
        SettingsCategory.HEAD_GESTURES,
        "Re-sync now",
        "Look ahead and nod once so Inami relearns how your Galaxy Buds sit.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.HEAD_GESTURE_DIAGNOSTICS,
        SettingsCategory.HEAD_GESTURES,
        "Share diagnostics",
        "Share the raw head-tracking frames from your Galaxy Buds for bug reports.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.GAPLESS_PLAYBACK,
        SettingsCategory.PLAYBACK,
        "Gapless playback",
        "Play queued tracks without added silence between them.",
        target = TRANSITION_TITLE,
    ),
    SettingsSearchEntry(
        SettingsSearchId.SMART_SHUFFLE,
        SettingsCategory.PLAYBACK,
        "Smart shuffle",
        "Shuffle songs that fit together. Works offline.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.CROSSFADE,
        SettingsCategory.PLAYBACK,
        "Crossfade",
        "Songs blend into each other, for as long as you like.",
        target = TRANSITION_TITLE,
    ),
    SettingsSearchEntry(
        SettingsSearchId.VOLUME_NORMALIZING,
        SettingsCategory.PLAYBACK,
        "Volume normalization",
        "Even out loudness between songs.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SKIP_SILENCE,
        SettingsCategory.PLAYBACK,
        "Skip silence",
        "Long silence in a song shrinks to a second.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SOUND_PLAYLISTS,
        SettingsCategory.LIBRARY,
        "Sound playlists",
        "Calm, Full energy, Upbeat and more, cut from how your songs sound.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.PLAYER_LOOK,
        SettingsCategory.PLAYER,
        "Player look",
        "Choose the player's style, save it as a preset, reset it or import a shared one.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.NOTIFICATION_ICON,
        SettingsCategory.NOTIFICATIONS,
        "Notification icon",
        "Pick the status bar icon shown while music plays, including the Inami mark.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.NOTIFICATION_BUTTONS,
        SettingsCategory.NOTIFICATIONS,
        "Notification buttons",
        "Choose up to four controls for the player card and put them in order.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.LIKE_DOWNLOADS,
        SettingsCategory.PLAYER,
        "Download liked songs",
        "Liking an online song downloads it.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.LIKE_LASTFM_LOVE,
        SettingsCategory.PLAYER,
        "Love on Last.fm",
        "Liking a song loves it on Last.fm.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.MINIMAL_QUICK_FILTER,
        SettingsCategory.LIBRARY,
        "Tidy artist list",
        "Hide broken artists and '- EP' suffixes.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.AUTO_ENRICH_METADATA,
        SettingsCategory.METADATA,
        "Enrich new songs by itself",
        "Look up covers, lyrics and genres when songs are added.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.YOUTUBE_DNS,
        SettingsCategory.YOUTUBE_MUSIC,
        "DNS for YouTube",
        "Another DNS where a network blocks YouTube.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.STRICT_SEARCH,
        SettingsCategory.YOUTUBE_MUSIC,
        "Strict search",
        "Stricter matching after the top three results.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.ENSURE_MUSIC_RESULTS,
        SettingsCategory.YOUTUBE_MUSIC,
        "Ensure results are music",
        "Hide videos and non-songs.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SEARCH_BY_LYRICS,
        SettingsCategory.LYRICS,
        "Search by lyrics",
        "Search through cached lyrics to find songs by their words.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SOUNDCLOUD,
        SettingsCategory.PROVIDERS,
        "SoundCloud",
        "Search and stream SoundCloud.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SOULSEEK,
        SettingsCategory.SOULSEEK,
        "Soulseek",
        "Search, stream and download from Soulseek.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SOULSEEK_SEARCH_RESULTS,
        SettingsCategory.SOULSEEK,
        "Soulseek results in search",
        "Shared files appear in search next to YouTube and SoundCloud.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SOULSEEK_STREAMING,
        SettingsCategory.SOULSEEK,
        "Play songs through Soulseek",
        "Search results play from a matching Soulseek file, with YouTube or SoundCloud as fallback.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SOULSEEK_PAGE,
        SettingsCategory.SOULSEEK,
        "Soulseek account",
        "Sign in to or out of Soulseek.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SOULSEEK_SHARING,
        SettingsCategory.SOULSEEK,
        "Sharing",
        "Music folders you share back, upload limits and who is downloading.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SOULSEEK_SHARED_SONGS,
        SettingsCategory.SOULSEEK,
        "Shared songs",
        "Include or leave out single songs from your Soulseek share.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SOULSEEK_MESSAGES,
        SettingsCategory.SOULSEEK,
        "Messages and rooms",
        "Private messages, chat rooms and your Soulseek wishlist.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SOULSEEK_BLOCK_BOTS,
        SettingsCategory.SOULSEEK,
        "Block bots",
        "Turn away uploads to generated bot names that scrape shares.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SOULSEEK_AUTO_PRIORITIZER,
        SettingsCategory.SOULSEEK,
        "Auto prioritizer",
        "Someone asking for the same song over 10 times in an hour waits.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SOULSEEK_STAY_ONLINE,
        SettingsCategory.SOULSEEK,
        "Stay online in the background",
        "Keep sharing and messages going with a quiet notification.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.DOWNLOAD_RESOLVED_SONGS,
        SettingsCategory.DOWNLOADS,
        IMPORTED_PLAYLISTS_TITLE,
        "Songs found online for a playlist you bring in are saved to your library.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.DOWNLOAD_WIFI_ONLY,
        SettingsCategory.DOWNLOADS,
        "Download on Wi-Fi only",
        "Queued downloads wait for Wi-Fi and never use mobile data.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.DOWNLOAD_FOLDER,
        SettingsCategory.DOWNLOADS,
        "Download folder",
        "Choose where downloaded music files are stored.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.EXTRA_SEARCH_INFORMATION,
        SettingsCategory.PROVIDERS,
        "Show resolving status",
        "Resolving and playback status on Search.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.LYRICS_LOOK,
        SettingsCategory.LYRICS,
        "Lyrics look",
        "Pick a lyrics preset, then tune text, colours, position, motion and blur.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.LYRICS_TIMING_OFFSET,
        SettingsCategory.LYRICS,
        "Timing offset",
        "Show synced lyrics earlier or later when they drift from the song.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.LYRICS_LOOSE_FILE_MATCHING,
        SettingsCategory.LYRICS,
        "Match similar file names",
        "Use lyric files named like the song, such as \"Title - Artist.lrc\".",
    ),
    SettingsSearchEntry(
        SettingsSearchId.FLOATING_LYRICS,
        SettingsCategory.LYRICS,
        "Floating lyrics",
        "Show synced lyrics in an overlay window above other apps.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.AUTOMATIC_SLEEP_TIMER,
        SettingsCategory.PLAYBACK,
        "Automatic sleep timer",
        "Fades the music out at bedtime, or once the phone lies unused.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.REMOVE_DUPLICATES,
        SettingsCategory.LIBRARY,
        "Remove duplicates",
        "Hide duplicate song copies automatically and keep the best version.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.PROCESS_LYRICS,
        SettingsCategory.LYRICS,
        "Clean up lyrics",
        "Clean lyrics by removing credit lines and section markers.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.WORD_SYNCED_LYRICS,
        SettingsCategory.LYRICS,
        "Word-by-word lyrics",
        "Highlight words as they're sung.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.PREDICTIVE_WORD_LYRICS,
        SettingsCategory.LYRICS,
        "Predictive word-by-word",
        "Guess word timing for line-synced lyrics.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.AUTO_ENRICH_ONLINE_ONLY,
        SettingsCategory.METADATA,
        "Only songs from online",
        "New downloads and streams, not your own files.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.PRE_INDEX_LYRICS,
        SettingsCategory.LYRICS,
        FAST_LYRICS_SEARCH_TITLE,
        "Reads all saved lyrics once, so searching by words is instant.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.PLAYLIST_COVERS,
        SettingsCategory.HOME,
        "Show album covers",
        "Show song artwork in playlists instead of track numbers.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.DEEZER_ARTIST_SEARCH,
        SettingsCategory.PROVIDERS,
        "Deezer artist search",
        "Find online artist matches and artwork with Deezer.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.FIND_MISSING_ALBUM_SONGS,
        SettingsCategory.NETWORKING,
        "Show missing album songs",
        "Check albums for songs you don't have and show them on the album page.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.AUTOPLAY_ONLINE_RECOMMENDATIONS,
        SettingsCategory.PLAYBACK,
        "Autoplay online recommendations",
        "Continue playback automatically with similar online songs.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.FRESH_MIX_SUGGESTIONS,
        SettingsCategory.PLAYBACK,
        "Fresh mix suggestions",
        "Offer a new mix after a few skips, a song on repeat or a long break.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.AUTO_DOWNLOAD_PLAYLISTS,
        SettingsCategory.DOWNLOADS,
        "Keep YouTube Music playlists offline",
        "Automatically queue every song from linked YouTube Music playlists.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.AUTO_DOWNLOAD_LIKED,
        SettingsCategory.DOWNLOADS,
        "Keep YouTube Music likes offline",
        "Download YouTube Music liked songs as a playlist.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.LASTFM_RECOMMENDATIONS,
        SettingsCategory.PLAYBACK,
        "Improve Song Radio with Last.fm",
        "Reorder Song Radio picks with your Last.fm profile.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.LASTFM_SCROBBLING,
        SettingsCategory.LAST_FM,
        "Last.fm scrobbling",
        "Submit completed plays to the connected Last.fm profile.",
        target = SCROBBLE_TITLE,
    ),
    SettingsSearchEntry(
        SettingsSearchId.REPLACE_SETTINGS_WITH_PROFILE,
        SettingsCategory.LAST_FM,
        "Profile picture in top bar",
        "Show your Last.fm profile picture instead of the top-bar settings button.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.OFFLINE_MODE,
        SettingsCategory.NETWORKING,
        "Offline mode",
        "Uses no internet at all. The music on this phone keeps playing.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.DATA_SAVER,
        SettingsCategory.NETWORKING,
        DATA_SAVER_TITLE,
        "Holds back what Inami loads by itself, on mobile data or always.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.LASTFM_TRACKING,
        SettingsCategory.LAST_FM,
        LASTFM_DATA_TITLE,
        "Control background profile refreshes, startup fetching and enabled scrobbles.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.AUTOMATIC_COMMENT_FETCH,
        SettingsCategory.NETWORKING,
        "Automatic comment fetching",
        "Load comments shortly after an online song begins playing.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.COMMENT_PROFILE_PICTURES,
        SettingsCategory.NETWORKING,
        "Comment profile pictures",
        "Load remote profile pictures beside song comments.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.ONLINE_TRANSLATIONS,
        SettingsCategory.TRANSLATION,
        "Online translations",
        "Lets Inami translate over the internet, by itself or when you ask.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SINGLE_TRANSLATION_ENGINE,
        SettingsCategory.TRANSLATION,
        ASK_OTHERS_TITLE,
        "Whether the next translator helps out when the first one has no answer.",
        target = TRANSLATORS_TITLE,
    ),
    SettingsSearchEntry(
        SettingsSearchId.AUTO_TRANSLATE_LYRICS,
        SettingsCategory.TRANSLATION,
        "Automatically translate lyrics",
        "Translate lyrics automatically when a song is opened.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.ONLINE_SONG_PRELOADING,
        SettingsCategory.NETWORKING,
        "Preload upcoming online songs",
        "Resolve upcoming online queue items before playback reaches them.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.TELEMETRY,
        SettingsCategory.DIAGNOSTICS,
        "Listening stats on this phone",
        "Counts what you use, so Inami can adapt to you. Nothing is sent anywhere.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.ADAPTIVE,
        SettingsCategory.ADAPTIVE,
        AdaptiveSearchTitle,
        "Changes Inami made from your habits, suggestions and lyrics source health",
    ),
    SettingsSearchEntry(
        SettingsSearchId.CHECK_FOR_UPDATES,
        SettingsCategory.ABOUT,
        "Check for updates",
        "See your version and look for a newer one.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SOURCE_CODE,
        SettingsCategory.ABOUT,
        "Source code",
        "Inami is free software under the GPLv3; get the source on GitHub.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.REMOTE_CONTROL_DEVICES,
        SettingsCategory.REMOTE,
        "Control other devices",
        "Connect to paired or nearby Inami devices and manage their saved connections.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.REMOTE_RECONNECT,
        SettingsCategory.REMOTE,
        "Reconnect automatically",
        "Reopen the last controlled device at startup and retry when a connection drops.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.REMOTE_ACCESS,
        SettingsCategory.REMOTE,
        "Remote access",
        "Allow other Inami devices on this local network to control this device.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.REMOTE_PAIRED_DEVICES,
        SettingsCategory.REMOTE,
        "Paired devices",
        "Rename, change access, revoke or forget devices that can control this one.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.REMOTE_PLAY_HERE,
        SettingsCategory.REMOTE,
        "Playing other libraries here",
        "Where another device's songs come from: this device's copy, a saved copy or a stream.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.REMOTE_SAVED_SONGS,
        SettingsCategory.REMOTE,
        "Saved songs",
        "Keep copies of other devices' songs, choose the space they may use, and clear them.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.REMOTE_ONLINE_MATCHES,
        SettingsCategory.REMOTE,
        "Online matches",
        "Play another device's song from online providers, and how certain a match must be.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.REMOTE_REPORT_PLAYS,
        SettingsCategory.REMOTE,
        "Report plays",
        "Add songs played here to the other device's history and statistics.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.REMOTE_SHARING,
        SettingsCategory.REMOTE,
        "Sharing",
        "What other devices may do and see: playback control, metadata, lookup details, artwork, lyrics and history.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.REMOTE_AUDIO_SHARING,
        SettingsCategory.REMOTE,
        "Audio",
        "Let other devices stream or save songs from this one, and how many at a time.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.REMOTE_REQUIRE_APPROVAL,
        SettingsCategory.REMOTE,
        "Require approval for new devices",
        "Allow each new device here, with the same code shown on both devices.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.USE_FALLBACKS,
        SettingsCategory.FALLBACKS,
        "Try other sources",
        "Look for the same song elsewhere when its own source fails.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.VISIONOS_FALLBACK,
        SettingsCategory.FALLBACKS,
        "Alternate YouTube client",
        "Faster starts and no bot checks; NewPipe and yt-dlp take over when it's refused.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.YOUTUBE_MUSIC_SEARCH_FALLBACK,
        SettingsCategory.FALLBACKS,
        "YouTube Music search fallback",
        "Repeat a refused YouTube search on YouTube Music.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SOUNDCLOUD_FALLBACK,
        SettingsCategory.FALLBACKS,
        "SoundCloud fallback",
        "Play the closest SoundCloud upload when no YouTube source can play a song.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.INVIDIOUS_FALLBACK,
        SettingsCategory.FALLBACKS,
        "Invidious fallback",
        "Stream YouTube through Invidious instances so YouTube never sees your address.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.YOUTUBE_FALLBACK_FOR_SOUNDCLOUD,
        SettingsCategory.FALLBACKS,
        "YouTube fallback for SoundCloud",
        "Look for a SoundCloud song on YouTube when SoundCloud can't stream it.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SKIP_UNPLAYABLE,
        SettingsCategory.FALLBACKS,
        "Skip songs that can't play",
        "Skip instead of stopping when no source can play a song.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.USUALLY_PLAYED_NOW,
        SettingsCategory.LIBRARY,
        UsuallyPlayedNowTitle,
        "See whether time-of-day sorting has enough plays or Last.fm history, and how to get more.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.TAILDRIVE,
        SettingsCategory.TAILDRIVE,
        SettingsCategory.TAILDRIVE.title,
        "Stream or save music shared over Tailscale, and choose what tapping a song does.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.DISCORD_STATUS,
        SettingsCategory.DISCORD,
        DiscordSearchTitle,
        "Show \"Listening to\" the artist, the song and its cover on your Discord profile.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.PLAYLIST_PAGE_STYLE,
        SettingsCategory.HOME,
        "Playlist page",
        "Show opened playlists and albums as Classic or Poster.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.LIBRARY_TAB_LAYOUT,
        SettingsCategory.HOME,
        "Albums tab",
        "Show albums as a list, cards or a grid.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.ARTIST_GRID_SHAPE,
        SettingsCategory.HOME,
        "Artist photo shape",
        "Circle, rounded or your corner radius for artist grids.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.NAVIGATION_LAYOUT,
        SettingsCategory.HOME,
        "Navigation layout",
        "Put the library tabs at the top or in a bar at the bottom.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.BOTTOM_BAR_STYLE,
        SettingsCategory.HOME,
        "Bottom bar style",
        "Floating, standard, text only or Spotlight bottom navigation, tab labels and album cover colours.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.SETUP_GUIDE,
        SettingsCategory.EXPLORE,
        "Setup guide",
        "Pick again what you want to do with Inami.",
    ),
    SettingsSearchEntry(
        SettingsSearchId.MUSIC_INSIGHT,
        SettingsCategory.LIBRARY,
        "Music Insight",
        "Listening time, top songs, artists, albums and genres, streaks and habits for this week, month, year or all time.",
    ),
)

internal val settingsSearchEntries: List<SettingsSearchEntry> =
    (namedSettingsEntries + settingsRowEntries).let { rows -> settingsPageEntries(rows) + rows }
        .let { known -> known + exploreEntries(known) }

private val suggestedSettings = listOf(
    SettingsCategory.PERSONALIZATION to SettingsCategory.PERSONALIZATION.title,
    SettingsCategory.PLAYBACK to "Sleep timer",
    SettingsCategory.LIBRARY to "Music folders",
    SettingsCategory.LYRICS to SettingsCategory.LYRICS.title,
)

private class SearchableSetting(val entry: SettingsSearchEntry, val order: Int) {
    val title = normalizeSearchText(entry.title)
    val description = normalizeSearchText(entry.description)
    val section = normalizeSearchText(entry.category.title)
    private val namedAliases = (settingsSearchAliases[entry.id].orEmpty() + entry.aliases).map(::normalizeSearchText)
    val aliases = namedAliases.joinToString(" ")
    val titleTokens = title.split(' ')
    val tokens = "$title $description $section $aliases".split(' ').filter { it.isNotBlank() }.distinct()

    fun isCalled(query: String) = query in namedAliases
}

private val searchableSettings by lazy(LazyThreadSafetyMode.PUBLICATION) {
    settingsSearchEntries.mapIndexed { index, entry -> SearchableSetting(entry, index) }
}

private class SettingsMatch(val setting: SearchableSetting, val titleRank: Int, val score: Int)

/** [isAvailable] runs before the list is cut to [maxResults], so hidden settings never push visible ones out. */
internal fun searchSettings(
    query: String,
    maxResults: Int = 10,
    isAvailable: (SettingsSearchEntry) -> Boolean = { true },
): List<SettingsSearchEntry> {
    if (query.isBlank()) {
        return suggestedSettings.mapNotNull { (category, title) ->
            settingsSearchEntries.firstOrNull { it.category == category && it.title == title }
        }.filter(isAvailable)
    }

    val normalizedQuery = normalizeSearchText(query)
    val queryTokens = normalizedQuery.split(' ').filter { it.isNotBlank() }
    if (queryTokens.isEmpty()) return emptyList()
    val candidates = searchableSettings.filter { isAvailable(it.entry) }
    // Typos are only guessed when nothing contains the words as they were typed.
    val direct = candidates.matching(normalizedQuery, queryTokens, ::literalTokenScore)
        .ifEmpty { candidates.matching(normalizedQuery, queryTokens, ::fuzzyTokenScore) }
    if (direct.isEmpty()) return emptyList()

    val relatedPages = direct.take(MAX_RELATED_PAGES).mapTo(mutableSetOf()) { it.category }
    val related = candidates.map { it.entry }.filter { it.category in relatedPages }
    return (direct + related).distinctBy { it.key }.take(maxResults)
}

private fun List<SearchableSetting>.matching(
    query: String,
    queryTokens: List<String>,
    tokenScore: (String, String) -> Int,
): List<SettingsSearchEntry> = mapNotNull { setting ->
    val scores = queryTokens.map { token -> setting.tokens.maxOf { tokenScore(token, it) } }
    if (scores.any { it < MINIMUM_TOKEN_SCORE }) return@mapNotNull null
    val phraseBoost = when {
        setting.title.contains(query) -> 80
        setting.description.contains(query) -> 40
        setting.aliases.contains(query) -> 30
        setting.section.contains(query) -> 20
        else -> 0
    }
    SettingsMatch(setting, setting.titleRank(query, queryTokens, tokenScore), scores.sum() + phraseBoost)
}.sortedWith(
    compareByDescending<SettingsMatch> { it.titleRank }.thenByDescending { it.score }.thenBy { it.setting.order },
).map { it.setting.entry }

private fun SearchableSetting.titleRank(
    query: String,
    queryTokens: List<String>,
    tokenScore: (String, String) -> Int,
): Int = when {
    title == query -> 4
    title.startsWith(query) || isCalled(query) -> 3
    " $title".contains(" $query") -> 2
    queryTokens.any { token -> titleTokens.none { tokenScore(token, it) >= MINIMUM_TOKEN_SCORE } } -> 0
    // The whole title is one typo away.
    titleTokens.size == queryTokens.size -> 2
    else -> 1
}

internal fun normalizeSearchText(value: String): String = buildString(value.length) {
    var previousWasSpace = true
    value.lowercase().forEach { character ->
        when {
            character.isLetterOrDigit() -> {
                append(character)
                previousWasSpace = false
            }
            !previousWasSpace -> {
                append(' ')
                previousWasSpace = true
            }
        }
    }
}.trim()

private fun literalTokenScore(query: String, candidate: String): Int = when {
    query == candidate -> 100
    candidate.startsWith(query) -> 90
    candidate.length >= 4 && query.startsWith(candidate) && query.length - candidate.length <= 2 -> 85
    query.length >= 3 && candidate.contains(query) -> 80
    else -> 0
}

private fun fuzzyTokenScore(query: String, candidate: String): Int {
    val literal = literalTokenScore(query, candidate)
    if (literal > 0) return literal
    val distance = levenshteinDistance(query, candidate)
    val allowedDistance = when {
        query.length <= 4 -> 1
        query.length <= 8 -> 2
        else -> 3
    }
    return if (distance <= allowedDistance) 75 - (distance * 8) else 0
}

private fun levenshteinDistance(left: String, right: String): Int {
    if (left == right) return 0
    if (left.isEmpty()) return right.length
    if (right.isEmpty()) return left.length
    var previous = IntArray(right.length + 1) { it }
    var current = IntArray(right.length + 1)
    left.forEachIndexed { leftIndex, leftCharacter ->
        current[0] = leftIndex + 1
        right.forEachIndexed { rightIndex, rightCharacter ->
            current[rightIndex + 1] = minOf(
                current[rightIndex] + 1,
                previous[rightIndex + 1] + 1,
                previous[rightIndex] + if (leftCharacter == rightCharacter) 0 else 1,
            )
        }
        val swap = previous
        previous = current
        current = swap
    }
    return previous[right.length]
}

private const val MINIMUM_TOKEN_SCORE = 67
private const val MAX_RELATED_PAGES = 2

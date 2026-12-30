package com.tanos.inami.feature.shell.settings

import com.tanos.inami.feature.shell.settings.audio.AUDIO_TERMS_TITLE
import com.tanos.inami.feature.shell.settings.audio.HI_FI_TITLE
import com.tanos.inami.feature.shell.settings.audio.SIGNAL_PATH_TITLE
import com.tanos.inami.feature.shell.settings.backup.CREATE_BACKUP_TITLE
import com.tanos.inami.feature.shell.settings.backup.IMPORT_TITLE
import com.tanos.inami.feature.shell.settings.backup.MOVE_DATA_TITLE
import com.tanos.inami.feature.shell.settings.backup.RESTORE_BACKUP_TITLE
import com.tanos.inami.feature.shell.settings.explore.exploreFeatures
import com.tanos.inami.feature.shell.settings.help.REPORT_TITLE
import com.tanos.inami.feature.shell.settings.lyrics.LYRICS_SOURCE_TITLE
import com.tanos.inami.feature.shell.settings.playback.TRANSITION_TITLE
import com.tanos.inami.feature.shell.settings.translation.ROMANIZED_LYRICS_TITLE
import com.tanos.inami.feature.shell.settings.translation.TARGET_LANGUAGE_TITLE
import com.tanos.inami.feature.shell.settings.translation.TRANSLATED_LYRICS_TITLE
import com.tanos.inami.feature.shell.settings.translation.TRANSLATORS_TITLE
import com.tanos.inami.feature.shell.settings.translation.WHOLE_LIBRARY_TITLE
import com.tanos.inami.feature.shell.storage.COVER_LIMIT_TITLE
import com.tanos.inami.feature.shell.storage.STREAM_LIMIT_TITLE
import com.tanos.inami.provider.DistributionChannel
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.ProviderEnvironment
import com.tanos.inami.provider.ProviderIds

/** Every page is a result, so a new page can't be missing from search. Pages with a row of the same name keep that row. */
internal fun settingsPageEntries(rows: List<SettingsSearchEntry>): List<SettingsSearchEntry> {
    val named = rows.mapTo(mutableSetOf()) { it.category to it.title }
    return SettingsCategory.entries.filter { (it to it.title) !in named }.map { category ->
        SettingsSearchEntry(
            id = null,
            category = category,
            title = category.title,
            description = category.description,
            aliases = settingsPageAliases[category].orEmpty(),
        )
    }
}

private val settingsPageAliases: Map<SettingsCategory, List<String>> = mapOf(
    SettingsCategory.EXPLORE to listOf("features discover tips tricks hidden", "what can inami do"),
    SettingsCategory.PERSONALIZATION to listOf("theme appearance personalization design customize"),
    SettingsCategory.HOME to listOf(
        "start page front page sections suggestions new releases",
        "navigation tabs bottom bar menu collections library layout",
    ),
    SettingsCategory.PLAYBACK to listOf("sound transitions queue radio"),
    SettingsCategory.PLAYER to listOf("now playing screen mini player"),
    SettingsCategory.TRANSLATION to listOf("translate lyrics language"),
    SettingsCategory.EXTERNAL_AUDIO to listOf(
        "airpods earbuds headphones bluetooth speaker",
        "hi-res lossless output dac dolby atmos",
    ),
    SettingsCategory.LIBRARY to listOf("scan folders playlists duplicates cleanup"),
    SettingsCategory.DOWNLOADS to listOf("offline music save songs"),
    SettingsCategory.METADATA to listOf(
        "covers artwork tags lyrics metadata enricher enrichment",
        "redo metadata refresh song info",
        "missing covers lyrics artwork look up again",
        "enrichment progress queue status retry",
    ),
    SettingsCategory.PROVIDERS to listOf(
        "music sources streaming engines providers online search",
        "accounts sign in login services connect",
    ),
    SettingsCategory.FALLBACKS to listOf("fallbacks playback error not playing broken stream skip"),
    SettingsCategory.TAILDRIVE to listOf("tailscale network share nas computer files"),
    SettingsCategory.YOUTUBE_MUSIC to listOf("youtube account sign in login playlists likes"),
    SettingsCategory.SPOTIFY to listOf("spotify account sign in login import playlists"),
    SettingsCategory.NOTIFICATIONS to listOf("status bar lock screen media controls"),
    SettingsCategory.NETWORKING to listOf("networking internet mobile data comments"),
    SettingsCategory.BACKUP_SYNC to listOf(
        "back up save settings export restore import",
        "new phone move transfer logins",
    ),
    SettingsCategory.REMOTE to listOf("desktop pc computer laptop control tablet"),
    SettingsCategory.DIAGNOSTICS to listOf("crash report bug problem support developer"),
    SettingsCategory.ABOUT to listOf("version credits licences help"),
    SettingsCategory.CROSS_SYNCING to listOf("cross syncing sync playlists youtube spotify accounts"),
    SettingsCategory.ADAPTIVE to listOf("learns habits automatic tuning personal suggestions undo changes"),
    SettingsCategory.PLUGINS to listOf("extensions add-ons repository install sources deezer"),
)

private fun row(
    page: SettingsCategory,
    title: String,
    description: String,
    vararg aliases: String,
    target: String = title,
    requires: ((ProviderEnvironment) -> Boolean)? = null,
) = SettingsSearchEntry(null, page, title, description, aliases.toList(), requires, target)

private fun needs(capability: ProviderCapability): (ProviderEnvironment) -> Boolean = { it.supports(capability) }

private val youTube: (ProviderEnvironment) -> Boolean = { it.has(ProviderIds.YOUTUBE) }

internal val settingsRowEntries: List<SettingsSearchEntry> = listOf(
    row(SettingsCategory.PERSONALIZATION, "Font", "Built-in typefaces, your own fonts, or the phone's", "typeface text style letters custom font"),
    row(SettingsCategory.PERSONALIZATION, "Corner radius", "Sharp or round: covers, mini player, buttons, cards, dialogs", "rounded square corners shape border sharp mini player reshape"),
    row(SettingsCategory.PERSONALIZATION, "App icon & name", "How Inami shows on your home screen", "launcher icon change logo rename app"),
    row(SettingsCategory.PERSONALIZATION, "Reduce motion", "Calmer transitions", "disable animations motion sickness accessibility less movement"),
    row(SettingsCategory.PLAYER, "Match album cover", "Mini player takes the cover's colours", "mini player colour artwork"),
    row(SettingsCategory.HOME, "Home style", "Standard, Big button, Columns, Title, Sentence or Chart", "home look layout design preset appearance blocks tiles covers top list greeting"),
    row(SettingsCategory.HOME, "Grow Home with me", "Home adds sections as you listen", "automatic sections your week forgotten favourites on this day"),
    row(SettingsCategory.HOME, "Manage tabs", "Show, hide and reorder library tabs", "library tabs order hide tab"),
    row(SettingsCategory.HOME, "Show tab labels", "Names under the icons", "bottom bar text icons only"),
    row(SettingsCategory.HOME, "Tab indicator", "How the open tab is marked", "selected tab pill highlight underline filled connected buttons headline big page names"),
    row(SettingsCategory.HOME, "Side bar style", "Page names or icons along one edge", "vertical text navigation left right rail sidebar"),
    row(SettingsCategory.PLAYER, "Skip button", "On the mini player, next to the play button", "mini player next button"),
    row(SettingsCategory.PLAYER, "Play circle", "A filled shape behind the mini player's play button", "mini player play button"),
    row(SettingsCategory.NOTIFICATIONS, "Show running tasks", "How downloads, scans and imports show", "activity indicator background tasks progress pill button strip mute"),
    row(SettingsCategory.HOME, "Artists tab", "Show artists as a list, cards or a grid", "artist layout grid list view"),
    row(SettingsCategory.HOME, "New releases", "New music from artists you play", "new albums singles releases followed artists"),
    row(SettingsCategory.HOME, "Your week", "Listening time per day on Home", "home section statistics chart days listened"),
    row(SettingsCategory.HOME, "A line for today", "A lyric from a song you have on repeat", "home section lyrics quote of the day"),
    row(SettingsCategory.HOME, "Forgotten favourites", "Songs you once loved, on Home", "home section rediscover old favorites"),
    row(SettingsCategory.HOME, "Almost there", "Songs about to reach a round number of plays", "home section milestone play count"),
    row(SettingsCategory.HOME, "Match my pace", "Songs that fit the speed you walk or run at", "home section running workout tempo bpm steps cadence"),
    row(SettingsCategory.HOME, "Still unheard", "Songs in your library you never played", "home section never played unplayed new"),
    row(SettingsCategory.PLAYER, "Progress bar style", "The shape of the seek bar", "wavy seek bar slider squiggly"),
    row(SettingsCategory.PLAYER, "Swipe to change song", "Swipe the album art or the whole page", "gesture swipe next previous skip"),
    row(SettingsCategory.PLAYBACK, "Sleep timer", "Stop the music after a while", "fall asleep stop music bedtime"),
    row(SettingsCategory.PLAYBACK, "Speed and pitch", "Play songs faster, slower, higher or deeper", "playback song speed tempo control play faster slow down speed up nightcore slowed semitone key transpose tune"),
    row(SettingsCategory.PLAYBACK, "Sound effects", "Bass boost, reverb, balance and mono", "bass booster stronger low end echo hall room 3d spatial left right one ear hearing single earbud mono stereo channel mix slowed reverb"),
    row(SettingsCategory.PLAYBACK, "Pause between songs", "Seconds of silence before the next song", "gap delay silence between tracks wait", target = TRANSITION_TITLE),
    row(SettingsCategory.PLAYBACK, "Fade when pausing", "The sound goes down and up gently", "soft pause resume smooth fade out in"),
    row(SettingsCategory.PLAYBACK, "Play when headphones connect", "Goes on by itself with headphones or in the car", "android auto bluetooth autoplay headset car start automatically resume earbuds"),
    row(SettingsCategory.PLAYBACK, "Play alongside other apps", "Music keeps playing when another app makes sound", "audio focus mix two apps at once video game duck background"),
    row(SettingsCategory.PLAYBACK, "Crossfade duration", "How long songs overlap", "fade length seconds", target = TRANSITION_TITLE),
    row(SettingsCategory.NETWORKING, "Online sound quality", "Best, or smaller to use less data", "stream quality bitrate kbps low high audio quality youtube", requires = needs(ProviderCapability.SEARCH)),
    row(SettingsCategory.LIBRARY, "Audio analysis", "Tempo, energy and mood of your songs", "bpm analyse songs index"),
    row(SettingsCategory.EXTERNAL_AUDIO, HI_FI_TITLE, "One button for direct, bit-perfect sound", "hifi hi-fi preset audiophile lossless hires dac one tap"),
    row(SettingsCategory.EXTERNAL_AUDIO, SIGNAL_PATH_TITLE, "Every step from the file to your ears", "proof bit perfect resampled sample rate what is playing"),
    row(SettingsCategory.EXTERNAL_AUDIO, AUDIO_TERMS_TITLE, "Bit-perfect, DoP, DSD rate, SACD level", "glossary explain meaning help audio words"),
    row(SettingsCategory.EXTERNAL_AUDIO, "Bit-perfect playback", "Send the file to the DAC unchanged", "hires hi-res lossless exclusive"),
    row(SettingsCategory.EXTERNAL_AUDIO, "Dolby Atmos & sound effects", "Your phone's own sound effects", "system equalizer surround spatial"),
    row(SettingsCategory.EXTERNAL_AUDIO, "Native DSD (DoP)", "Send DSD files to the DAC as they are", "dsf dff sacd"),
    row(SettingsCategory.LIBRARY, "Music folders", "Folders Inami scans", "add folder scan sd card exclude directory", "where is my music"),
    row(SettingsCategory.LIBRARY, "Automatic playlists", "On repeat, forgotten favourites and more", "auto playlists smart playlists on repeat disliked"),
    row(SettingsCategory.LIBRARY, "Skip-aware ranking", "Songs you skip count less", "listening habits skipped songs suggestions"),
    row(SettingsCategory.LIBRARY, "Mix in online songs", "Online songs between your own", "radio shuffle discover online", requires = needs(ProviderCapability.STREAM)),
    row(SettingsCategory.LIBRARY, "Match similar titles", "Treat small title differences as one song", "duplicates remaster live versions", target = "Remove duplicates"),
    row(SettingsCategory.LIBRARY, "Merge artist spellings", "Group one artist's different spellings", "duplicate artists names", target = "Remove duplicates"),
    row(
        SettingsCategory.SOULSEEK, "Upgrade to lossless", "Replace lossy files with Soulseek copies", "flac better quality mp3",
        requires = needs(ProviderCapability.LIBRARY_UPGRADE),
    ),
    row(SettingsCategory.LIBRARY, "Predict song BPM", "Estimate the tempo of your songs", "tempo beats per minute"),
    row(SettingsCategory.METADATA, "Covers", "Where album art comes from", "info sources album artwork cover art order deezer itunes", "redo covers only"),
    row(SettingsCategory.METADATA, "Genres & tags", "Where genres, years and credits come from", "metadata tags info sources", "redo only genres"),
    row(SettingsCategory.METADATA, "Artist photos", "Where artist pictures come from", "artist covers images info sources"),
    row(SettingsCategory.METADATA, "Comments", "Where comments on songs come from", "community comments soundcloud last.fm youtube info sources", requires = needs(ProviderCapability.COMMENTS)),
    row(SettingsCategory.METADATA, "Get more sources", "Install sources for song info", "plugins install deezer add provider"),
    row(SettingsCategory.METADATA, "When to look things up", "While playing, when songs are added, or only when you ask", "when to look up info enrich after scan while playing"),
    row(SettingsCategory.METADATA, "Write info into your music files", "So other apps and players see it too", "apply metadata save tags embed cover write files"),
    row(
        SettingsCategory.METADATA, "Better covers for streamed songs", "Sharper artwork while you stream", "improve streamed album covers sharp online songs",
        requires = needs(ProviderCapability.STREAM),
    ),
    row(SettingsCategory.METADATA, "Test sources", "Check that each source answers", "provider health broken source not working"),
    row(SettingsCategory.METADATA, "Look inside a song's info", "Every field and where it came from", "metadata inspector fields json sources per song"),
    row(
        SettingsCategory.METADATA, "Your own sources", "Connect a web address yourself", "custom provider json html scrape api url",
        requires = { it.channel == DistributionChannel.FULL },
    ),
    row(SettingsCategory.LYRICS, "Customize lyrics", "Fonts, colours, spacing and motion", "lyrics text size blur alignment"),
    row(SettingsCategory.LYRICS, LYRICS_SOURCE_TITLE, "The internet, your own files, or both", "lyrics source prefer online local only files off none"),
    row(SettingsCategory.LYRICS, "Lyrics sources", "Which services online lyrics come from", "lyrics providers musixmatch lrclib"),
    row(SettingsCategory.LYRICS, "Export synced lyrics", "Save .lrc files next to your songs", "lrc files save lyrics"),
    row(SettingsCategory.TRANSLATION, WHOLE_LIBRARY_TITLE, "Every song with lyrics, in one go", "save all song translations now batch translate offline", "auto save translations store translated lyrics"),
    row(SettingsCategory.TRANSLATION, TRANSLATORS_TITLE, "Who translates, and who is asked first", "translation engines google deepl musixmatch translators order"),
    row(SettingsCategory.TRANSLATION, TARGET_LANGUAGE_TITLE, "The language you read", "target language english"),
    row(SettingsCategory.TRANSLATION, "Automatically translate comments", "Comments in your language", "translate comments", requires = needs(ProviderCapability.COMMENTS)),
    row(SettingsCategory.TRANSLATION, TRANSLATED_LYRICS_TITLE, "Instead of the original, or small above it", "small translation above original both languages bilingual dual lyrics"),
    row(SettingsCategory.TRANSLATION, ROMANIZED_LYRICS_TITLE, "Foreign lyrics in letters you can sing along to", "romanization romanized romaji romaja pinyin latin letters transliteration japanese korean chinese russian pronunciation"),
    row(SettingsCategory.TRANSLATION, "Show translate icon on lyrics", "A button on the lyrics page", "translate button hide"),
    row(SettingsCategory.DOWNLOADS, "Concurrent downloads", "How many songs download at once", "parallel downloads speed limit"),
    row(
        SettingsCategory.PROVIDERS, "Hide explicit songs", "Leave out songs YouTube Music marks as explicit",
        "explicit clean kids children swearing parental filter content", requires = needs(ProviderCapability.SEARCH),
    ),
    row(
        SettingsCategory.PROVIDERS, "Identify songs with Shazam", "Names the song playing around you",
        "song recognition music recognizer microphone listen what song is this permission", requires = needs(ProviderCapability.RECOGNITION),
    ),
    row(
        SettingsCategory.PROVIDERS, "Hide AI music", "Leave out artists on community lists of AI music",
        "ai generated artists blocklist block suno udio slop anti ai", "spotai surasshu blocked artists",
        requires = needs(ProviderCapability.SEARCH),
    ),
    row(SettingsCategory.YOUTUBE_MUSIC, "Skip non-music parts", "SponsorBlock for music videos", "sponsorblock intro outro talking", requires = youTube),
    row(SettingsCategory.YOUTUBE_MUSIC, "Open YouTube links in Inami", "Links from other apps play here", "default app links youtube", requires = youTube),
    row(SettingsCategory.YOUTUBE_MUSIC, "Custom yt-dlp flags", "Extra options for downloads", "custom arguments command line", requires = youTube),
    row(SettingsCategory.YOUTUBE_MUSIC, "Songs prepared ahead", "Search and playlist songs made ready before you tap one", "newpipe resolve amount preload", requires = youTube),
    row(SettingsCategory.LAST_FM, "Bring Last.fm favourites into your library", "Loved and most played songs", "import loved tracks top songs"),
    row(
        SettingsCategory.LAST_FM, SCROBBLE_RULES_TITLE, "After half the song or 4 minutes, or by limits of your own",
        "scrobble rule percentage minimum length minutes standard custom limit",
    ),
    row(
        SettingsCategory.NOTIFICATIONS, ALL_NOTIFICATIONS_TITLE, "Turn kinds of notifications on or off",
        "turn off disable stop silence mute alerts sound downloads song info backup reminder channels",
    ),
    row(SettingsCategory.LAST_FM, "Import history", "Your old plays from Last.fm", "download scrobbles listening history"),
    row(SettingsCategory.LAST_FM, "API key", "Use your own Last.fm key", "last.fm key secret"),
    row(SettingsCategory.STORAGE, COVER_LIMIT_TITLE, "How many covers stay on the phone", "image cache size limit artwork cache storage"),
    row(
        SettingsCategory.STORAGE, STREAM_LIMIT_TITLE, "How much streamed music stays on the phone", "stream cache size limit song cache offline replay",
        requires = needs(ProviderCapability.STREAM),
    ),
    row(SettingsCategory.STORAGE, "Recycling bin", "Deleted songs stay restorable for a while", "trash restore deleted songs undelete"),
    row(SettingsCategory.BACKUP_SYNC, CREATE_BACKUP_TITLE, "Settings, playlists and stats in one file", "export save back up now settings"),
    row(SettingsCategory.BACKUP_SYNC, RESTORE_BACKUP_TITLE, "Bring settings and playlists back", "import load backup recover"),
    row(
        SettingsCategory.BACKUP_SYNC, MOVE_DATA_TITLE, "To another phone, online and locked with a password",
        "send receive transfer data new phone online cloud upload link temporary password",
    ),
    row(SettingsCategory.BACKUP_SYNC, "Export listening history", "Every listen as a table for a spreadsheet", "csv excel sheets plays log stats scrobbles download my data"),
    row(SettingsCategory.BACKUP_SYNC, "Remind me once a month", "A notification when the last backup gets old", "backup reminder notification"),
    row(
        SettingsCategory.BACKUP_SYNC, IMPORT_TITLE, "Playlists, equalizer presets and stats",
        "import from spotify", "import from youtube music", "import from apple music", "import from poweramp",
        "spotify apple music poweramp musicolet m3u csv takeout playlists import",
        "switch from another player coming from",
    ),
    row(SettingsCategory.BACKUP_SYNC, "Account logins", "Move your sign-ins to another device", "transfer login encrypted passphrase"),
    row(SettingsCategory.DIAGNOSTICS, REPORT_TITLE, "Collects what is needed, you decide where it goes", "report a bug issue", "bug report crash feedback support contact github"),
    row(SettingsCategory.DIAGNOSTICS, "View logs", "App logs and crash reports", "error log crash report bug"),
    row(SettingsCategory.DIAGNOSTICS, "Profiled diagnostics", "Record a session and export it", "performance recording zip export"),
    row(
        SettingsCategory.ABOUT,
        "What's new",
        "What changed in every version",
        "whats new changelog change log release notes patch notes",
        "latest changes new features version history",
    ),
    row(
        SettingsCategory.ABOUT,
        "Look for updates by itself",
        "Asks once a day whether there is a newer Inami",
        "automatic update check new version notify",
        requires = { it.channel == DistributionChannel.FULL },
    ),
    row(SettingsCategory.ABOUT, "Open-source licences", "Libraries Inami is built with", "licenses third party"),
    row(SettingsCategory.ABOUT, "Privacy policy", "What Inami stores and sends", "privacy data tracking"),
)

private val unavailableFeatures: Map<String, String> = buildMap {
    listOf("chromecast", "cast", "google cast", "cast to tv").forEach { put(it, "Chromecast") }
}

/** The feature someone looks for when Inami doesn't have it yet, so search doesn't answer with something unrelated. */
internal fun settingsFeatureNotAvailableYet(query: String): String? = unavailableFeatures[normalizeSearchText(query)]

/** What Explore lists and no page or row is named after. */
internal fun exploreEntries(known: List<SettingsSearchEntry>): List<SettingsSearchEntry> {
    val titles = known.mapTo(mutableSetOf()) { it.title.lowercase() }
    return exploreFeatures.filter { it.title.lowercase() !in titles }.map { feature ->
        SettingsSearchEntry(
            id = null,
            category = SettingsCategory.EXPLORE,
            title = feature.title,
            description = feature.sentence,
            aliases = listOf(feature.keywords),
            requires = feature.requires,
        )
    }
}

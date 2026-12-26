package com.tanos.inami.feature.shell.settings.explore

import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.ManageSearch
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AppShortcut
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BedtimeOff
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GTranslate
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PictureInPicture
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.feature.shell.nav.DeviceCapabilities
import com.tanos.inami.feature.shell.nav.EqualizerSettings
import com.tanos.inami.feature.shell.nav.HeadGestures
import com.tanos.inami.feature.shell.nav.LyricsAppearance
import com.tanos.inami.feature.shell.nav.MusicInsight
import com.tanos.inami.feature.shell.nav.PlayerLook
import com.tanos.inami.feature.shell.nav.ProgressBarStyles
import com.tanos.inami.feature.shell.nav.MusicServers
import com.tanos.inami.feature.shell.nav.TaildriveBrowser
import com.tanos.inami.feature.shell.settings.AdaptiveSearchTitle
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsGroupTint
import com.tanos.inami.feature.shell.settings.SettingsSearchId
import com.tanos.inami.feature.shell.settings.backup.IMPORT_TITLE
import com.tanos.inami.feature.shell.settings.settingsCategoryIcon
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ColorSource
import com.tanos.inami.model.ExternalAudioMode
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.FeatureStatus
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.colorSource
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.HigherQualitySongs
import com.tanos.inami.provider.ui.ProviderEnvironment

internal enum class ExploreGroup(val title: String, val tint: SettingsGroupTint) {
    SOUND("Sound", SettingsGroupTint.PRIMARY),
    LYRICS("Lyrics", SettingsGroupTint.TERTIARY),
    FIND("Find music", SettingsGroupTint.SECONDARY),
    LIBRARY("Your library", SettingsGroupTint.PRIMARY),
    RELAX("Relax", SettingsGroupTint.TERTIARY),
    DEVICES("Devices", SettingsGroupTint.SECONDARY),
    LOOK("Make it yours", SettingsGroupTint.PRIMARY),
}

internal sealed interface FeatureState {
    data object On : FeatureState

    data object SetUp : FeatureState

    /** Nothing to switch on: it is there whenever someone opens it. */
    data object Ready : FeatureState

    data class NotHere(val reason: String) : FeatureState
}

internal sealed interface FeaturePlace {
    data class Setting(val page: SettingsCategory, val key: String? = null) : FeaturePlace

    data class Page(val route: NavKey) : FeaturePlace

    data object SleepSheet : FeaturePlace
}

/** Everything the states below are read from, collected once for the whole page. */
internal data class ExploreFacts(
    val settings: AppSettings,
    val features: Map<FeatureId, FeatureStatus> = emptyMap(),
    val lastFmSignedIn: Boolean = false,
    val discordOn: Boolean = false,
    val remoteOn: Boolean = false,
    val taildriveChosen: Boolean = false,
    val serverAdded: Boolean = false,
    val adapts: Boolean = false,
    val widgets: Int = 0,
    val galaxyBudsSeen: Boolean = false,
    val usbHost: Boolean = true,
    val sdk: Int = Build.VERSION.SDK_INT,
) {
    fun of(id: FeatureId): FeatureState = when (features[id]) {
        FeatureStatus.Working, is FeatureStatus.Partly, is FeatureStatus.Paused -> FeatureState.On
        else -> FeatureState.SetUp
    }
}

/**
 * One thing Inami can do. [title] is also what settings search calls it; [keywords] matter only for features that
 * search doesn't know from a settings row.
 */
internal class FeatureEntry(
    val group: ExploreGroup,
    val title: String,
    val sentence: String,
    val icon: ImageVector,
    val place: FeaturePlace,
    val keywords: String = "",
    val requires: (ProviderEnvironment) -> Boolean = { true },
    val state: (ExploreFacts) -> FeatureState = { FeatureState.Ready },
)

private fun on(value: Boolean): FeatureState = if (value) FeatureState.On else FeatureState.SetUp

private fun setting(page: SettingsCategory, id: SettingsSearchId) = FeaturePlace.Setting(page, id.name)

private fun row(page: SettingsCategory, title: String) = FeaturePlace.Setting(page, "${page.name}/$title")

private fun provider(id: String): (ProviderEnvironment) -> Boolean = { it.has(id) }

private fun capability(capability: ProviderCapability): (ProviderEnvironment) -> Boolean = { it.supports(capability) }

/** The key settings search gives a feature it has no row for. */
internal val exploreSearchKey: (FeatureEntry) -> String = { "${SettingsCategory.EXPLORE.name}/${it.title}" }

internal val exploreFeatures: List<FeatureEntry> = buildList {
    fun feature(
        group: ExploreGroup,
        title: String,
        sentence: String,
        icon: ImageVector,
        place: FeaturePlace,
        keywords: String = "",
        requires: (ProviderEnvironment) -> Boolean = { true },
        state: (ExploreFacts) -> FeatureState = { FeatureState.Ready },
    ) = add(FeatureEntry(group, title, sentence, icon, place, keywords, requires, state))

    with(ExploreGroup.SOUND) {
        feature(this, "Equalizer", "Shape the sound yourself or start from a preset", Icons.Rounded.Equalizer, FeaturePlace.Page(EqualizerSettings)) {
            it.of(FeatureId.EQUALIZER)
        }
        feature(
            this, "AutoEq for your headphones", "Corrections measured for thousands of headphones", Icons.Rounded.Hearing,
            FeaturePlace.Page(EqualizerSettings), keywords = "autoeq headphone correction profile harman iem earphones",
        )
        feature(
            this, "USB DAC", "Send the music to a DAC untouched", Icons.Rounded.Usb,
            setting(SettingsCategory.EXTERNAL_AUDIO, SettingsSearchId.EXTERNAL_AUDIO),
        ) {
            if (!it.usbHost) {
                FeatureState.NotHere("This phone can't use USB devices")
            } else {
                on(it.settings.externalAudio.mode != ExternalAudioMode.ANDROID_AUDIO)
            }
        }
        feature(
            this, "Volume normalization", "Quiet and loud songs play equally loud", Icons.Rounded.LinearScale,
            setting(SettingsCategory.PLAYBACK, SettingsSearchId.VOLUME_NORMALIZING),
        ) { it.of(FeatureId.VOLUME_LEVELLING) }
        feature(
            this, "Skip silence", "No more waiting for the hidden track", Icons.Rounded.FastForward,
            setting(SettingsCategory.PLAYBACK, SettingsSearchId.SKIP_SILENCE),
        ) { it.of(FeatureId.SKIP_SILENCE) }
        feature(
            this, "Crossfade", "One song melts into the next", Icons.Rounded.GraphicEq,
            setting(SettingsCategory.PLAYBACK, SettingsSearchId.CROSSFADE),
        ) { on(it.settings.crossfadeEnabled) }
        feature(
            this, "Smart shuffle", "Shuffles songs that fit together", Icons.Rounded.Shuffle,
            setting(SettingsCategory.PLAYBACK, SettingsSearchId.SMART_SHUFFLE),
        ) { on(it.settings.smartShuffleEnabled) }
        feature(
            this, "Device capabilities", "What this phone and your headphones can play", Icons.Rounded.PhoneAndroid,
            FeaturePlace.Page(DeviceCapabilities),
        )
    }
    with(ExploreGroup.LYRICS) {
        feature(
            this, "Online lyrics", "For songs that came without any", Icons.Rounded.CloudDownload,
            row(SettingsCategory.LYRICS, "Lyrics sources"), keywords = "find lyrics internet synced lrclib",
        ) { facts ->
            // Without a source only the lyrics in the files show, and those are not what this is about.
            if (facts.features[FeatureId.ONLINE_LYRICS] is FeatureStatus.Partly) FeatureState.SetUp else facts.of(FeatureId.ONLINE_LYRICS)
        }
        feature(
            this, "Word-by-word lyrics", "Each word lights up as it is sung", Icons.Rounded.Mic,
            setting(SettingsCategory.LYRICS, SettingsSearchId.WORD_SYNCED_LYRICS),
        ) { on(it.settings.wordSyncedLyrics) }
        feature(
            this, "Automatically translate lyrics", "Your language under every line", Icons.Rounded.GTranslate,
            setting(SettingsCategory.TRANSLATION, SettingsSearchId.AUTO_TRANSLATE_LYRICS),
        ) { it.of(FeatureId.AUTO_TRANSLATE) }
        feature(
            this, "Floating lyrics", "Lyrics on top of other apps", Icons.Rounded.PictureInPicture,
            setting(SettingsCategory.LYRICS, SettingsSearchId.FLOATING_LYRICS),
        ) { it.of(FeatureId.FLOATING_LYRICS) }
        feature(
            this, "Search by lyrics", "Find a song by a line you remember", Icons.AutoMirrored.Rounded.ManageSearch,
            setting(SettingsCategory.LYRICS, SettingsSearchId.SEARCH_BY_LYRICS),
        ) { on(it.settings.searchByLyricsEnabled) }
        feature(this, "Lyrics look", "Fonts, colours and motion of the lyrics page", Icons.Rounded.Lyrics, FeaturePlace.Page(LyricsAppearance))
    }
    with(ExploreGroup.FIND) {
        feature(
            this, "YouTube", "Search and play what isn't on your phone", Icons.Rounded.TravelExplore,
            setting(SettingsCategory.YOUTUBE_MUSIC, SettingsSearchId.YOUTUBE_ENGINE), requires = provider(ProviderIds.YOUTUBE),
        ) { it.of(FeatureId.YOUTUBE) }
        feature(
            this, "SoundCloud", "Remixes, sets and new artists", Icons.Rounded.GraphicEq,
            setting(SettingsCategory.PROVIDERS, SettingsSearchId.SOUNDCLOUD), requires = provider(ProviderIds.SOUNDCLOUD),
        ) { on(it.settings.soundCloudSearchEnabled) }
        feature(
            this, "Soulseek", "Rare and lossless files from other people's collections", Icons.Rounded.Hub,
            setting(SettingsCategory.SOULSEEK, SettingsSearchId.SOULSEEK), requires = provider(ProviderIds.SOULSEEK),
        ) { it.of(FeatureId.SOULSEEK) }
        feature(
            this, "Identify songs", "Search names the song playing around you", Icons.Rounded.Mic,
            row(SettingsCategory.PROVIDERS, "Identify songs with Shazam"), requires = capability(ProviderCapability.RECOGNITION),
        ) { on(it.settings.songRecognitionConsent) }
        feature(
            this, "Download liked songs", "A tap on the heart keeps the song", Icons.Rounded.Favorite,
            setting(SettingsCategory.PLAYER, SettingsSearchId.LIKE_DOWNLOADS), requires = capability(ProviderCapability.DOWNLOAD),
        ) { it.of(FeatureId.LIKE_DOWNLOADS) }
        feature(
            this, "Autoplay online recommendations", "The music goes on when your queue ends", Icons.Rounded.PlayCircle,
            setting(SettingsCategory.PLAYBACK, SettingsSearchId.AUTOPLAY_ONLINE_RECOMMENDATIONS), requires = capability(ProviderCapability.STREAM),
        ) { it.of(FeatureId.AUTOPLAY) }
        feature(
            this, "Fresh mix suggestions", "Offers something else when you keep skipping", Icons.Rounded.AutoAwesome,
            setting(SettingsCategory.PLAYBACK, SettingsSearchId.FRESH_MIX_SUGGESTIONS), requires = capability(ProviderCapability.STREAM),
        ) { it.of(FeatureId.FRESH_MIX) }
        feature(
            this, "Skip non-music parts", "SponsorBlock cuts intros and talking from videos", Icons.Rounded.FastForward,
            row(SettingsCategory.YOUTUBE_MUSIC, "Skip non-music parts"), requires = provider(ProviderIds.YOUTUBE),
        ) { on(it.settings.sponsorBlock.enabled && it.settings.streamingEnabled) }
        feature(
            this, "Data saver", "Stream and browse with far less mobile data", Icons.Rounded.DataSaverOn,
            setting(SettingsCategory.NETWORKING, SettingsSearchId.DATA_SAVER), requires = capability(ProviderCapability.STREAM),
        ) { on(it.settings.networking.dataSaver) }
        feature(
            this, "New releases", "New music from artists you play, on Home", Icons.Rounded.NewReleases,
            row(SettingsCategory.HOME, "New releases"),
        ) { on(it.settings.homeLayout.isVisible(HomeSection.NEW_RELEASES)) }
    }
    with(ExploreGroup.LIBRARY) {
        feature(
            this, "Enrich new songs by itself", "Covers, lyrics and genres for songs you add", Icons.Rounded.AutoAwesome,
            setting(SettingsCategory.METADATA, SettingsSearchId.AUTO_ENRICH_METADATA),
        ) { it.of(FeatureId.AUTO_SONG_INFO) }
        feature(
            this, "Sound playlists", "Calm, upbeat or full of energy, picked by how songs sound", Icons.Rounded.Album,
            setting(SettingsCategory.LIBRARY, SettingsSearchId.SOUND_PLAYLISTS),
        )
        feature(
            this, "Remove duplicates", "Shows the best copy and hides the rest", Icons.Rounded.Difference,
            setting(SettingsCategory.LIBRARY, SettingsSearchId.REMOVE_DUPLICATES),
        ) { on(it.settings.hideDuplicatesEnabled) }
        feature(
            this, "Upgrade to lossless", "Swaps MP3s for lossless copies from Soulseek", Icons.Rounded.HighQuality,
            FeaturePlace.Page(HigherQualitySongs), requires = capability(ProviderCapability.LIBRARY_UPGRADE),
        ) { if (it.of(FeatureId.SOULSEEK) == FeatureState.On) FeatureState.Ready else FeatureState.SetUp }
        feature(
            this, "Match my pace", "Songs that fit your steps, on Home", Icons.AutoMirrored.Rounded.DirectionsRun,
            row(SettingsCategory.HOME, "Match my pace"),
        ) { on(it.settings.homeLayout.isVisible(HomeSection.MATCH_MY_PACE)) }
        feature(
            this, "Music Insight", "What, when and how much you listen", Icons.Rounded.Insights, FeaturePlace.Page(MusicInsight),
            keywords = "statistics stats listening time top songs top artists recap wrapped year",
        )
        feature(
            this, "Last.fm scrobbling", "Keeps your listening history in your account", Icons.Rounded.History,
            setting(SettingsCategory.LAST_FM, SettingsSearchId.LASTFM_SCROBBLING),
        ) { on(it.lastFmSignedIn && it.settings.scrobblingEnabled) }
        feature(
            this, IMPORT_TITLE, "Playlists, equalizer presets and stats move with you", Icons.Rounded.SwapHoriz,
            row(SettingsCategory.BACKUP_SYNC, IMPORT_TITLE),
        )
        feature(
            this, "Playlist sync", "The same playlists here and in your accounts", Icons.Rounded.Sync,
            FeaturePlace.Setting(SettingsCategory.CROSS_SYNCING), requires = capability(ProviderCapability.CROSS_SYNC),
        )
    }
    with(ExploreGroup.RELAX) {
        feature(this, "Ambience", "Rain, ocean, streams and noise", Icons.Rounded.Waves, setting(SettingsCategory.AMBIENCE, SettingsSearchId.AMBIENCE))
        feature(
            this, "Fall asleep", "A sound that fades out after a while", Icons.Rounded.Bedtime, FeaturePlace.SleepSheet,
            keywords = "sleep timer rain noise bedtime night stop music fade out",
        )
        feature(
            this, "Automatic sleep timer", "Stops the music once you have dozed off", Icons.Rounded.BedtimeOff,
            setting(SettingsCategory.PLAYBACK, SettingsSearchId.AUTOMATIC_SLEEP_TIMER),
        ) { on(it.settings.automaticSleepTimerEnabled) }
    }
    with(ExploreGroup.DEVICES) {
        feature(
            this, "Head gestures", "Tilt your head for the next song", settingsCategoryIcon(SettingsCategory.HEAD_GESTURES), FeaturePlace.Page(HeadGestures()),
        ) {
            when {
                it.settings.headGestures.enabled -> FeatureState.On
                it.galaxyBudsSeen -> FeatureState.SetUp
                else -> FeatureState.NotHere("Needs Galaxy Buds with head tracking")
            }
        }
        feature(
            this, "Remote", "Control Inami on another device, or play its songs here", Icons.Rounded.Devices,
            FeaturePlace.Setting(SettingsCategory.REMOTE),
        ) { on(it.remoteOn) }
        feature(
            this, "Taildrive", "Music from your own computer, over Tailscale", Icons.Rounded.AccountTree, FeaturePlace.Page(TaildriveBrowser),
        ) { on(it.taildriveChosen) }
        feature(
            this, "Your own server", "Music from Navidrome, Jellyfin or another Subsonic server", Icons.Rounded.Dns,
            FeaturePlace.Page(MusicServers),
        ) { on(it.serverAdded) }
        feature(
            this, "Discord", "Friends see what you're listening to", Icons.Rounded.Forum, FeaturePlace.Setting(SettingsCategory.DISCORD),
        ) { on(it.discordOn) }
    }
    with(ExploreGroup.LOOK) {
        feature(this, "Player look", "Many looks to choose from, each yours to change", Icons.Rounded.Style, FeaturePlace.Page(PlayerLook))
        feature(
            this, "Home screen widgets", "Design your own in Widget Studio", Icons.Rounded.Widgets,
            setting(SettingsCategory.WIDGETS, SettingsSearchId.HOME_SCREEN_WIDGETS),
        ) { on(it.widgets > 0) }
        feature(
            this, "Colours from your wallpaper", "Inami matches the rest of your phone", Icons.Rounded.Wallpaper,
            setting(SettingsCategory.PERSONALIZATION, SettingsSearchId.DYNAMIC_COLOR),
        ) { if (it.sdk < Build.VERSION_CODES.S) FeatureState.NotHere("Needs Android 12") else on(it.settings.colorSource(true) == ColorSource.WALLPAPER) }
        feature(
            this, "Colours from the album cover", "The app changes with the song that plays", Icons.Rounded.Palette,
            setting(SettingsCategory.PERSONALIZATION, SettingsSearchId.SYNC_THEME_TO_ALBUM),
        ) { on(it.settings.syncThemeToAlbum) }
        feature(
            this, "Font", "Built-in typefaces or a font of your own", Icons.Rounded.FontDownload,
            row(SettingsCategory.PERSONALIZATION, "Font"),
        )
        feature(
            this, "Progress bar style", "Wavy, thin, thick and more", Icons.Rounded.Tune, FeaturePlace.Page(ProgressBarStyles),
        )
        feature(
            this, "App icon & name", "How Inami looks on your home screen", Icons.Rounded.AppShortcut,
            row(SettingsCategory.PERSONALIZATION, "App icon & name"),
        )
        feature(
            this, AdaptiveSearchTitle, "Learns your habits, on this phone only", Icons.Rounded.AutoMode,
            setting(SettingsCategory.ADAPTIVE, SettingsSearchId.ADAPTIVE),
        ) { on(it.adapts) }
    }
}

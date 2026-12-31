package com.tanos.inami.feature.shell.settings

import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AltRoute
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DataSaverOn
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Downloading
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.AvTimer
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.GTranslate
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.Explicit
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryAddCheck
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Recommend
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SavedSearch
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.ShuffleOn
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Source
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Stream
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.RoundedCorner
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.Pending
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Abc
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import com.tanos.inami.feature.shell.settings.data.DATA_SAVER_TITLE
import com.tanos.inami.feature.shell.settings.downloads.DOWNLOAD_SOURCE_TITLE
import com.tanos.inami.feature.shell.settings.downloads.IMPORTED_PLAYLISTS_TITLE
import com.tanos.inami.feature.shell.settings.look.COLOURS_FROM_TITLE
import com.tanos.inami.feature.shell.settings.look.COVER_TINT_TITLE
import com.tanos.inami.feature.shell.settings.lyrics.FAST_LYRICS_SEARCH_TITLE
import com.tanos.inami.feature.shell.settings.lyrics.LYRICS_SOURCE_TITLE
import com.tanos.inami.feature.shell.settings.playback.TRANSITION_TITLE
import com.tanos.inami.feature.shell.settings.translation.ASK_OTHERS_TITLE
import com.tanos.inami.feature.shell.settings.translation.TARGET_LANGUAGE_TITLE
import com.tanos.inami.feature.shell.settings.translation.ROMANIZED_LYRICS_TITLE
import com.tanos.inami.feature.shell.settings.translation.TRANSLATED_LYRICS_TITLE
import com.tanos.inami.feature.shell.settings.translation.WHOLE_LIBRARY_TITLE
import com.tanos.inami.feature.shell.storage.COVER_LIMIT_TITLE
import com.tanos.inami.feature.shell.storage.STREAM_LIMIT_TITLE

internal fun settingsIconFor(title: String): ImageVector = SettingsIcons[title]?.invoke() ?: Icons.Filled.Tune

@Composable
internal fun SettingsRowIcon(title: String, icon: ImageVector? = null, enabled: Boolean = true) {
    val resolved = remember(title, icon) { icon ?: settingsIconFor(title) }
    val (container, tint) = settingsToneColors()
    Box(Modifier.alpha(if (enabled) 1f else SettingsDisabledAlpha)) {
        SettingsIconTile(resolved, container, tint)
    }
}

@Composable
internal fun SettingsTitleRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    subtitleColor: Color = Color.Unspecified,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth().then(searchTargetModifier(title)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsRowIcon(title = title, icon = icon, enabled = enabled)
        SettingsRowText(
            title = title,
            subtitle = subtitle,
            enabled = enabled,
            subtitleColor = subtitleColor.takeOrElse { MaterialTheme.colorScheme.onSurfaceVariant },
            modifier = Modifier.weight(1f),
        )
    }
}


private val SettingsIcons: Map<String, () -> ImageVector> = mapOf(
    "AMOLED dark" to { Icons.Filled.Contrast },
    "Try other sources" to { Icons.AutoMirrored.Filled.AltRoute },
    "Alternate YouTube client" to { Icons.Filled.ViewInAr },
    "YouTube Music search fallback" to { Icons.AutoMirrored.Filled.ManageSearch },
    "SoundCloud fallback" to { SoundCloudLogo },
    "Invidious fallback" to { Icons.Filled.Shield },
    "Parallel fallbacks" to { Icons.AutoMirrored.Filled.CallSplit },
    "YouTube fallback for SoundCloud" to { Icons.Filled.SwapHoriz },
    "Skip songs that can't play" to { Icons.Filled.SkipNext },
    COLOURS_FROM_TITLE to { Icons.Filled.ColorLens },
    COVER_TINT_TITLE to { Icons.Filled.Album },
    "Rich haptics" to { Icons.Filled.Vibration },
    "Reduce motion" to { Icons.Filled.Animation },
    TRANSITION_TITLE to { Icons.Filled.SwapHoriz },
    "Smart shuffle" to { Icons.Filled.ShuffleOn },
    "Volume normalization" to { Icons.Filled.GraphicEq },
    "Skip silence" to { Icons.Filled.FastForward },
    "Speed and pitch" to { Icons.Filled.Speed },
    "Export listening history" to { Icons.Filled.TableChart },
    "Sound effects" to { Icons.Filled.SurroundSound },
    "Pause between songs" to { Icons.Filled.HourglassEmpty },
    "Fade when pausing" to { Icons.AutoMirrored.Filled.VolumeDown },
    "Play when headphones connect" to { Icons.Filled.Headphones },
    "Play alongside other apps" to { Icons.Filled.Layers },
    "Sound playlists" to { Icons.Filled.GraphicEq },
    "Floating lyrics" to { Icons.Filled.PictureInPicture },
    "Remove duplicates" to { Icons.Filled.FilterNone },
    "Clean up lyrics" to { Icons.Filled.Lyrics },
    "Word-by-word lyrics" to { Icons.Filled.Lyrics },
    "Predictive word-by-word" to { Icons.Filled.AutoAwesome },
    "Enrich new songs by itself" to { Icons.Filled.AutoFixHigh },
    "Only songs from online" to { Icons.Filled.Cloud },
    "Tidy artist list" to { Icons.Filled.FilterList },
    "Better covers for streamed songs" to { Icons.Filled.Image },
    "Deezer artist search" to { Icons.Filled.PersonSearch },
    "Hide explicit songs" to { Icons.Filled.Explicit },
    "Identify songs with Shazam" to { Icons.Filled.Mic },
    "Hide AI music" to { Icons.Filled.SmartToy },
    "Skip non-music parts" to { Icons.Filled.ContentCut },
    "Keep synced lyrics in time" to { Icons.Filled.Lyrics },
    "Strict search" to { Icons.Filled.SavedSearch },
    "DNS for YouTube" to { Icons.Filled.Dns },
    "Ensure results are music" to { Icons.Filled.MusicNote },
    "Search by lyrics" to { Icons.Filled.FindInPage },
    FAST_LYRICS_SEARCH_TITLE to { Icons.Filled.Inventory2 },
    "Show resolving status" to { Icons.Filled.Insights },
    "Show album covers" to { Icons.Filled.PhotoLibrary },
    "When the queue ends" to { Icons.Filled.Recommend },
    "Keep YouTube Music playlists offline" to { Icons.Filled.DownloadForOffline },
    "Keep YouTube Music likes offline" to { Icons.Filled.Favorite },
    "Improve Song Radio with Last.fm" to { LastFmLogo },
    "Last.fm scrobbling" to { LastFmLogo },
    "Profile picture in top bar" to { Icons.Filled.ManageAccounts },
    "YouTube" to { YouTubeLogo },
    "SoundCloud" to { SoundCloudLogo },
    "Soulseek" to { SoulseekLogo },
    "Offline mode" to { Icons.Filled.AirplanemodeActive },
    DATA_SAVER_TITLE to { Icons.Filled.DataSaverOn },
    COVER_LIMIT_TITLE to { Icons.Filled.Image },
    STREAM_LIMIT_TITLE to { Icons.Filled.Stream },
    "Show missing album songs" to { Icons.Filled.LibraryAddCheck },
    "Automatic comment fetching" to { Icons.Filled.Forum },
    "Comment profile pictures" to { Icons.Filled.AccountCircle },
    "Online translations" to { Icons.Filled.Translate },
    ASK_OTHERS_TITLE to { Icons.AutoMirrored.Filled.AltRoute },
    "Preload upcoming online songs" to { Icons.Filled.Downloading },
    IMPORTED_PLAYLISTS_TITLE to { Icons.Filled.Download },
    "Download on Wi-Fi only" to { Icons.Filled.Wifi },
    "Listening stats on this phone" to { Icons.Filled.QueryStats },
    "Automatic sleep timer" to { Icons.Filled.Bedtime },
    "Automatically translate lyrics" to { Icons.Filled.Translate },
    "Automatically translate comments" to { Icons.Filled.Forum },
    WHOLE_LIBRARY_TITLE to { Icons.Filled.Save },
    "Show translate icon on lyrics" to { Icons.Filled.GTranslate },
    TRANSLATED_LYRICS_TITLE to { Icons.Filled.Subtitles },
    ROMANIZED_LYRICS_TITLE to { Icons.Filled.Abc },
    "Playlist sync" to { Icons.Filled.Sync },
    "Match the output's sample rate" to { Icons.Filled.Speed },
    "Dolby Atmos & sound effects" to { Icons.Filled.SurroundSound },
    "Bit-perfect playback" to { Icons.Filled.HighQuality },
    "Resample rates the DAC can't play" to { Icons.Filled.Transform },
    "Native DSD (DoP)" to { Icons.Filled.Memory },
    "Stay connected while paused" to { Icons.Filled.Usb },
    "SACD reference level (+6 dB)" to { Icons.Filled.Album },
    "Full-resolution decoding" to { Icons.Filled.Hd },
    "Try the next source" to { Icons.Filled.SkipNext },
    "Saved songs" to { Icons.Filled.LibraryMusic },
    "Online matches" to { Icons.Filled.Public },
    "Report plays" to { Icons.Filled.Analytics },
    "Reconnect when Inami starts" to { Icons.Filled.RestartAlt },
    "Reconnect automatically" to { Icons.Filled.Autorenew },
    "Remote access" to { Icons.Filled.Devices },
    "Playback control" to { Icons.Filled.SettingsRemote },
    "Send metadata" to { Icons.Filled.Description },
    "Lookup details" to { Icons.Filled.TravelExplore },
    "Send artwork" to { Icons.Filled.Image },
    "Full-size artwork" to { Icons.Filled.Fullscreen },
    "Send lyrics" to { Icons.Filled.Lyrics },
    "Send listening history" to { Icons.Filled.History },
    "Send play statistics" to { Icons.Filled.BarChart },
    "Full library access" to { Icons.Filled.LibraryMusic },
    "Playlist access" to { Icons.AutoMirrored.Filled.QueueMusic },
    "Allow streaming" to { Icons.Filled.Stream },
    "Simultaneous transfers" to { Icons.Filled.SwapVert },
    "Require approval for new devices" to { Icons.Filled.VerifiedUser },
    "Show on the local network" to { Icons.Filled.Wifi },
    "Start automatically" to { Icons.Filled.PowerSettingsNew },
    "Keep available in background" to { Icons.Filled.NotificationsActive },
    "Player look" to { Icons.Filled.Style },
    "Manage current player style" to { Icons.Filled.Bookmarks },
    "Progress bar style" to { Icons.Filled.Timelapse },
    "Customize floating lyrics" to { Icons.Filled.PictureInPictureAlt },
    "Music folders" to { Icons.Filled.Folder },
    "Music Insight" to { Icons.Filled.Insights },
    "Upgrade to lossless" to { Icons.Filled.HighQuality },
    "Lyrics sources" to { Icons.Filled.Source },
    LYRICS_SOURCE_TITLE to { Icons.Filled.Public },
    "Export synced lyrics" to { Icons.Filled.IosShare },
    "Output" to { Icons.Filled.Speaker },
    "Volume" to { Icons.AutoMirrored.Filled.VolumeUp },
    "Sample rate" to { Icons.Filled.GraphicEq },
    "Buffer" to { Icons.Filled.Storage },
    "Convert DSD to" to { Icons.Filled.Transform },
    "Resampler quality" to { Icons.Filled.Tune },
    "YouTube toolkit" to { Icons.Filled.SystemUpdate },
    "Auto update" to { Icons.Filled.Healing },
    "Fixed rate" to { Icons.Filled.Speed },
    "Equalizer" to { Icons.Filled.Equalizer },
    "Sleep timer" to { Icons.Filled.Bedtime },
    "Download folder" to { Icons.Filled.FolderOpen },
    "Lyrics look" to { Icons.Filled.Lyrics },
    "Timing offset" to { Icons.Filled.AvTimer },
    "Match similar file names" to { Icons.Filled.FindReplace },
    "Swipe to change song" to { Icons.Filled.Swipe },
    "Concurrent downloads" to { Icons.Filled.Downloading },
    "Corner radius" to { Icons.Filled.RoundedCorner },
    "Tab indicator" to { Icons.Filled.Tab },
    "Navigation layout" to { Icons.Filled.Dashboard },
    "Bottom bar style" to { Icons.Filled.Tab },
    "Show tab labels" to { Icons.AutoMirrored.Filled.Label },
    "Match album cover" to { Icons.Filled.Image },
    "Skip button" to { Icons.Filled.SkipNext },
    "Play circle" to { Icons.Filled.PlayCircle },
    "Show running tasks" to { Icons.Filled.Pending },
    TARGET_LANGUAGE_TITLE to { Icons.Filled.Language },
    "Songs prepared ahead" to { Icons.Filled.Speed },
    "Match similar titles" to { Icons.Filled.FindReplace },
    "Merge artist spellings" to { Icons.Filled.Group },
    "Float decoding for lossy formats" to { Icons.Filled.Hd },
    "Show several releases" to { Icons.Filled.LibraryMusic },
    "Bring Last.fm favourites into your library" to { Icons.Filled.Favorite },
    "Skip-aware ranking" to { Icons.Filled.SkipNext },
    "Mix in online songs" to { Icons.Filled.Public },
    "Hold shuffle for Radio" to { Icons.Filled.Radio },
    "Running tasks are muted" to { Icons.Filled.NotificationsOff },
    "Use the recycling bin" to { Icons.Filled.Delete },
    "Keep deleted songs for" to { Icons.Filled.Schedule },
    DOWNLOAD_SOURCE_TITLE to { Icons.Filled.Source },
    "Fresh mix suggestions" to { Icons.Filled.AutoAwesome },
    "Download liked songs" to { Icons.Filled.DownloadForOffline },
    "Love on Last.fm" to { Icons.Filled.Favorite },
)

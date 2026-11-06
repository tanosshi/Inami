package com.tanos.inami.feature.shell.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.QueueMusic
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
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Downloading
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
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material.icons.filled.LibraryAddCheck
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PersonSearch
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
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.ShuffleOn
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Source
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Stream
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.SurroundSound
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
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import kotlin.math.absoluteValue

internal fun settingsIconFor(title: String): ImageVector = SettingsIcons[title]?.invoke() ?: Icons.Filled.Tune

@Composable
internal fun SettingsRowIcon(title: String, icon: ImageVector? = null, enabled: Boolean = true) {
    val resolved = remember(title, icon) { icon ?: settingsIconFor(title) }
    val (container, tint) = settingsIconColors(title)
    Box(Modifier.alpha(if (enabled) 1f else DisabledIconAlpha)) {
        SettingsIconTile(resolved, container, tint)
    }
}

private const val DisabledIconAlpha = 0.38f

@Composable
internal fun SettingsTitleRow(title: String, subtitle: String? = null, icon: ImageVector? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsRowIcon(title = title, icon = icon)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
@ReadOnlyComposable
internal fun settingsIconColors(title: String): Pair<Color, Color> =
    MaterialTheme.colorScheme.iconTone(title.hashCode().absoluteValue % 3)

private fun ColorScheme.iconTone(index: Int): Pair<Color, Color> = when (index) {
    0 -> primaryContainer to onPrimaryContainer
    1 -> secondaryContainer to onSecondaryContainer
    else -> tertiaryContainer to onTertiaryContainer
}

// Lambdas keep icon construction lazy: only rows that are actually shown build their vector.
private val SettingsIcons: Map<String, () -> ImageVector> = mapOf(
    "AMOLED dark (pure black)" to { Icons.Filled.Contrast },
    "Use fallbacks" to { Icons.Filled.AltRoute },
    "visionOS client" to { Icons.Filled.ViewInAr },
    "YouTube Music search fallback" to { Icons.AutoMirrored.Filled.ManageSearch },
    "SoundCloud fallback" to { Icons.Filled.Cloud },
    "Invidious fallback" to { Icons.Filled.Shield },
    "Parallel fallbacks" to { Icons.AutoMirrored.Filled.CallSplit },
    "yt-dlp nightly builds" to { Icons.Filled.NightsStay },
    "YouTube fallback for SoundCloud" to { Icons.Filled.SwapHoriz },
    "Skip songs that can't play" to { Icons.Filled.SkipNext },
    "Material You dynamic color" to { Icons.Filled.ColorLens },
    "Sync theme to album cover" to { Icons.Filled.Album },
    "Expressive vibrations" to { Icons.Filled.Vibration },
    "Reduce motion" to { Icons.Filled.Animation },
    "Gapless playback" to { Icons.Filled.LinearScale },
    "Smart shuffle" to { Icons.Filled.ShuffleOn },
    "Crossfade" to { Icons.Filled.SwapHoriz },
    "Volume normalization" to { Icons.Filled.GraphicEq },
    "Floating lyrics" to { Icons.Filled.PictureInPicture },
    "Remove duplicates" to { Icons.Filled.FilterNone },
    "Process lyrics" to { Icons.Filled.Lyrics },
    "Word-by-word lyrics" to { Icons.Filled.Lyrics },
    "Predictive word-by-word" to { Icons.Filled.AutoAwesome },
    "Auto-enrich metadata" to { Icons.Filled.AutoFixHigh },
    "Only enrich online songs" to { Icons.Filled.Cloud },
    "Minimal quick filter" to { Icons.Filled.FilterList },
    "Improve streamed album covers" to { Icons.Filled.Image },
    "Deezer artist search" to { Icons.Filled.PersonSearch },
    "Strict search" to { Icons.Filled.SavedSearch },
    "Ensure results are music" to { Icons.Filled.MusicNote },
    "Search by lyrics" to { Icons.Filled.FindInPage },
    "Pre-index lyrics" to { Icons.Filled.Inventory2 },
    "Show search activity status" to { Icons.Filled.Insights },
    "Show album covers" to { Icons.Filled.PhotoLibrary },
    "Autoplay online recommendations" to { Icons.Filled.Recommend },
    "Download all playlist songs" to { Icons.Filled.DownloadForOffline },
    "Download all liked songs" to { Icons.Filled.Favorite },
    "Improve Song Radio with Last.fm" to { Icons.Filled.Radio },
    "Last.fm scrobbling" to { Icons.Filled.History },
    "Profile picture in top bar" to { Icons.Filled.ManageAccounts },
    "YouTube" to { Icons.Filled.SmartDisplay },
    "SoundCloud" to { Icons.Filled.Cloud },
    "Soulseek" to { Icons.Filled.Hub },
    "Offline mode" to { Icons.Filled.AirplanemodeActive },
    "Show missing album songs" to { Icons.Filled.LibraryAddCheck },
    "Automatic comment fetching" to { Icons.Filled.Forum },
    "Comment profile pictures" to { Icons.Filled.AccountCircle },
    "Online translations" to { Icons.Filled.Translate },
    "Use one translation engine" to { Icons.Filled.Language },
    "Preload upcoming online songs" to { Icons.Filled.Downloading },
    "Download resolved songs" to { Icons.Filled.Download },
    "Download on Wi-Fi only" to { Icons.Filled.Wifi },
    "Telemetry" to { Icons.Filled.QueryStats },
    "Automatic sleep timer" to { Icons.Filled.Bedtime },
    "Automatically translate lyrics" to { Icons.Filled.Translate },
    "Automatically translate comments" to { Icons.Filled.Forum },
    "Auto save translations" to { Icons.Filled.Save },
    "Show translate icon on lyrics" to { Icons.Filled.GTranslate },
    "Enable cross-syncing" to { Icons.Filled.Sync },
    "Match the output's sample rate" to { Icons.Filled.Speed },
    "Dolby Atmos & sound effects" to { Icons.Filled.SurroundSound },
    "Bit-perfect playback" to { Icons.Filled.HighQuality },
    "Resample rates the DAC can't play" to { Icons.Filled.Transform },
    "Native DSD (DoP)" to { Icons.Filled.Memory },
    "Pause when disconnected" to { Icons.Filled.PauseCircle },
    "Resume after reconnect" to { Icons.Filled.PlayCircle },
    "Stay connected while paused" to { Icons.Filled.Usb },
    "SACD reference level (+6 dB)" to { Icons.Filled.Album },
    "Full-resolution decoding" to { Icons.Filled.Hd },
    "No background" to { Icons.Filled.LayersClear },
    "Auto-contrast text" to { Icons.Filled.Contrast },
    "Lock on screen" to { Icons.Filled.Lock },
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
    "Notification style" to { Icons.Filled.Notifications },
    "Customize floating lyrics" to { Icons.Filled.PictureInPictureAlt },
    "Music folders" to { Icons.Filled.Folder },
    "Upgrade to lossless" to { Icons.Filled.HighQuality },
    "Lyrics providers" to { Icons.Filled.Source },
    "Export synced lyrics" to { Icons.Filled.IosShare },
    "Enrich specific category" to { Icons.Filled.Category },
    "Apply metadata" to { Icons.Filled.DoneAll },
    "Output" to { Icons.Filled.Speaker },
    "Volume" to { Icons.AutoMirrored.Filled.VolumeUp },
    "Sample rate" to { Icons.Filled.GraphicEq },
    "Buffer" to { Icons.Filled.Storage },
    "If the DAC can't play" to { Icons.Filled.Warning },
    "Convert DSD to" to { Icons.Filled.Transform },
    "Resampler quality" to { Icons.Filled.Tune },
    "yt-dlp" to { Icons.Filled.SystemUpdate },
    "Fixed rate" to { Icons.Filled.Speed },
    "Equalizer" to { Icons.Filled.Equalizer },
    "Sleep timer" to { Icons.Filled.Bedtime },
    "Account linked" to { Icons.Filled.AccountCircle },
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
    "Play button background" to { Icons.Filled.PlayCircle },
    "Activity indicator" to { Icons.Filled.Pending },
    "Translation engines" to { Icons.Filled.Translate },
    "Language to translate to" to { Icons.Filled.Language },
    "Save all song translations now" to { Icons.Filled.Save },
    "Lyrics index" to { Icons.Filled.Inventory2 },
    "NewPipe resolve amount" to { Icons.Filled.Speed },
    "Font Style" to { Icons.Filled.TextFields },
)

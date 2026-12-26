package com.tanos.inami.feature.shell.settings

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.tanos.inami.feature.shell.settings.songinfo.SongInfoDestination

/**
 * Every page outside settings that a settings page leads to. Nothing here has a default: the shell provides one complete
 * set, so a settings page opened from Home, a notification or a sheet has the same working rows as one opened from the
 * directory.
 */
@Immutable
internal class SettingsLinks(
    val librarySources: () -> Unit,
    val connectLastFm: () -> Unit,
    val progressStyles: () -> Unit,
    val notificationStyle: () -> Unit,
    val downloads: () -> Unit,
    val playerLook: () -> Unit,
    val corners: () -> Unit,
    val lyricsAppearance: () -> Unit,
    val floatingLyrics: () -> Unit,
    val metadataInspector: () -> Unit,
    val songInfo: (SongInfoDestination) -> Unit,
    val equalizer: () -> Unit,
    val storage: () -> Unit,
    val recyclingBin: () -> Unit,
    val deviceCapabilities: () -> Unit,
    val headGestures: (settingId: String?) -> Unit,
    val taildrive: () -> Unit,
    val musicServers: () -> Unit,
    val playlistSync: (playlistId: Long) -> Unit,
    val translationProgress: () -> Unit,
    val musicInsight: () -> Unit,
    val audioIndex: () -> Unit,
    val bpmPredictor: () -> Unit,
    val recommendationAnalysis: () -> Unit,
    val stats: () -> Unit,
    val logs: () -> Unit,
    val debug: () -> Unit,
    val performanceLab: () -> Unit,
)

internal val LocalSettingsLinks = staticCompositionLocalOf<SettingsLinks> { error("Settings pages need the shell's links") }

package com.tanos.inami.feature.shell.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.runtime.Composable
import com.tanos.inami.data.AutoDownloadActivity
import com.tanos.inami.data.YouTubeMusicAutoDownloadState
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.OnlineService

class YouTubeMusicSettingsActions(
    val account: OnlineAccountActions,
    val onAutoplaySimilarChange: (Boolean) -> Unit,
    val onFreshMixSuggestionsChange: (Boolean) -> Unit,
    val onAutoDownloadPlaylistsChange: (Boolean) -> Unit,
    val onAutoDownloadLikedChange: (Boolean) -> Unit,
    val onStartDownloads: () -> Unit,
    val onNeedDownloadFolder: () -> Unit,
    val onOpenCrossSync: () -> Unit,
    val onOpenDownloads: () -> Unit,
    val onOpenPlayback: () -> Unit,
)

@Composable
internal fun YouTubeMusicSettingsContent(
    settings: AppSettings,
    connection: YouTubeMusicConnection,
    autoDownload: YouTubeMusicAutoDownloadState,
    actions: YouTubeMusicSettingsActions,
) {
    val connected = connection is YouTubeMusicConnection.Connected

    OnlineAccountCard(OnlineService.YOUTUBE_MUSIC, connection, actions.account)

    SettingsSubheader("More")
    SettingsNavigationRow(
        icon = Icons.Rounded.CloudDownload,
        title = "Offline downloads",
        subtitle = when {
            !connected -> "Available once your account is linked"
            settings.youtubeMusicAutoDownloadPlaylists || settings.youtubeMusicAutoDownloadLiked -> "On · in Downloads"
            else -> "Off · in Downloads"
        },
        onClick = actions.onOpenDownloads,
    )
    SettingsNavigationRow(
        icon = Icons.Rounded.PlayCircle,
        title = "Autoplay and mixes",
        subtitle = if (settings.autoplaySimilarSongs) "On · in Playback" else "Off · in Playback",
        onClick = actions.onOpenPlayback,
    )
    SettingsNavigationRow(
        icon = Icons.Rounded.Sync,
        title = "Playlist sync",
        subtitle = if (settings.crossSyncEnabled) "On" else "Off",
        onClick = actions.onOpenCrossSync,
    )
}

@Composable
internal fun YouTubeMusicAutoDownloadRows(
    settings: AppSettings,
    hasFolder: Boolean,
    connection: YouTubeMusicConnection,
    autoDownload: YouTubeMusicAutoDownloadState,
    actions: YouTubeMusicSettingsActions,
) {
    val connected = connection is YouTubeMusicConnection.Connected
    val manualActivity = autoDownload.manual
    SwitchRow(
        title = "Keep YouTube Music playlists offline",
        subtitle = autoDownloadSubtitle(connected, autoDownload.playlists, "Download every playlist song"),
        checked = settings.youtubeMusicAutoDownloadPlaylists,
        enabled = connected,
        onCheckedChange = { enabled ->
            if (enabled && !hasFolder) actions.onNeedDownloadFolder() else actions.onAutoDownloadPlaylistsChange(enabled)
        },
    )
    SwitchRow(
        title = "Keep YouTube Music likes offline",
        subtitle = autoDownloadSubtitle(connected, autoDownload.liked, "Download your Liked songs playlist"),
        checked = settings.youtubeMusicAutoDownloadLiked,
        enabled = connected,
        onCheckedChange = { enabled ->
            if (enabled && !hasFolder) actions.onNeedDownloadFolder() else actions.onAutoDownloadLikedChange(enabled)
        },
    )
    SettingsActionRow(
        title = "Download everything now",
        subtitle = when {
            !connected -> "Needs a linked YouTube Music account"
            !hasFolder -> "Choose a download folder first"
            manualActivity is AutoDownloadActivity.Preparing -> manualActivity.progressLabel()
            else -> "Queue missing playlist songs"
        },
        actionLabel = when {
            hasFolder || !connected -> "Start"
            else -> "Pick folder"
        },
        onClick = { if (!hasFolder && connected) actions.onNeedDownloadFolder() else actions.onStartDownloads() },
        enabled = connected && manualActivity is AutoDownloadActivity.Idle,
        busy = manualActivity is AutoDownloadActivity.Preparing,
        icon = Icons.Rounded.CloudDownload,
    )
}

private fun autoDownloadSubtitle(connected: Boolean, activity: AutoDownloadActivity, idle: String): String = when {
    !connected -> "Link your account first."
    activity is AutoDownloadActivity.Preparing -> activity.progressLabel()
    activity is AutoDownloadActivity.Undoing -> "Stopping downloads and removing copies…"
    else -> idle
}

private fun AutoDownloadActivity.Preparing.progressLabel(): String =
    "Preparing playlist ${done + 1} of $total…"

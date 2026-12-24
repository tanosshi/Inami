package com.tanos.inami.feature.shell.settings

import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.model.FeatureId
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.runtime.Composable
import com.tanos.inami.data.AutoDownloadActivity
import com.tanos.inami.data.YouTubeMusicAutoDownloadState
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.model.AppSettings

class YouTubeMusicDownloadActions(
    val onAutoDownloadPlaylistsChange: (Boolean) -> Unit,
    val onAutoDownloadLikedChange: (Boolean) -> Unit,
    val onStartDownloads: () -> Unit,
)

@Composable
internal fun YouTubeMusicAutoDownloadRows(
    settings: AppSettings,
    connection: YouTubeMusicConnection,
    autoDownload: YouTubeMusicAutoDownloadState,
    actions: YouTubeMusicDownloadActions,
) {
    val connected = connection is YouTubeMusicConnection.Connected
    val manualActivity = autoDownload.manual
    val health = LocalFeatureHealth.current
    SwitchRow(
        title = "Keep YouTube Music playlists offline",
        subtitle = autoDownloadSubtitle(autoDownload.playlists, "Download every playlist song"),
        checked = settings.youtubeMusicAutoDownloadPlaylists,
        onCheckedChange = actions.onAutoDownloadPlaylistsChange,
        feature = FeatureId.YOUTUBE_PLAYLIST_DOWNLOADS,
    )
    SwitchRow(
        title = "Keep YouTube Music likes offline",
        subtitle = autoDownloadSubtitle(autoDownload.liked, "Download your Liked songs playlist"),
        checked = settings.youtubeMusicAutoDownloadLiked,
        onCheckedChange = actions.onAutoDownloadLikedChange,
        feature = FeatureId.YOUTUBE_LIKE_DOWNLOADS,
    )
    SettingsActionRow(
        title = "Download everything now",
        subtitle = when {
            !connected -> "Needs a linked YouTube Music account"
            manualActivity is AutoDownloadActivity.Preparing -> manualActivity.progressLabel()
            else -> "Queue missing playlist songs"
        },
        actionLabel = "Start",
        onClick = { health.turnOn(FeatureId.DOWNLOADS) { actions.onStartDownloads() } },
        enabled = connected && manualActivity is AutoDownloadActivity.Idle,
        busy = manualActivity is AutoDownloadActivity.Preparing,
        icon = Icons.Rounded.CloudDownload,
    )
}

private fun autoDownloadSubtitle(activity: AutoDownloadActivity, idle: String): String = when {
    activity is AutoDownloadActivity.Preparing -> activity.progressLabel()
    activity is AutoDownloadActivity.Undoing -> "Stopping downloads and removing copies…"
    else -> idle
}

private fun AutoDownloadActivity.Preparing.progressLabel(): String =
    "Preparing playlist ${done + 1} of $total…"

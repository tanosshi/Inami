package com.tanos.inami.feature.shell.settings

import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.feature.shell.R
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
        title = stringResource(R.string.settings_keep_youtube_music_playlists_offline),
        subtitle = autoDownloadSubtitle(autoDownload.playlists, stringResource(R.string.settings_download_every_playlist_song)),
        checked = settings.youtubeMusicAutoDownloadPlaylists,
        onCheckedChange = actions.onAutoDownloadPlaylistsChange,
        feature = FeatureId.YOUTUBE_PLAYLIST_DOWNLOADS,
    )
    SwitchRow(
        title = stringResource(R.string.settings_keep_youtube_music_likes_offline),
        subtitle = autoDownloadSubtitle(autoDownload.liked, stringResource(R.string.settings_download_your_liked_songs_playlist)),
        checked = settings.youtubeMusicAutoDownloadLiked,
        onCheckedChange = actions.onAutoDownloadLikedChange,
        feature = FeatureId.YOUTUBE_LIKE_DOWNLOADS,
    )
    SettingsActionRow(
        title = stringResource(R.string.settings_download_everything_now),
        subtitle = when {
            !connected -> stringResource(R.string.settings_needs_a_linked_youtube_music_account)
            manualActivity is AutoDownloadActivity.Preparing -> manualActivity.progressLabel()
            else -> stringResource(R.string.settings_queue_missing_playlist_songs)
        },
        actionLabel = stringResource(R.string.settings_start),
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

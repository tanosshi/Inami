package com.tanos.inami.feature.shell.settings

import com.tanos.inami.designsystem.InamiMotion
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.AutoDownloadActivity
import com.tanos.inami.data.YouTubeMusicAutoDownloadState
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.model.AppSettings

class YouTubeMusicSettingsActions(
    val onBrowserLogin: () -> Unit,
    val onCookieFile: () -> Unit,
    val onRefresh: () -> Unit,
    val onDisconnect: () -> Unit,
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

    Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) {
        AnimatedContent(
            targetState = connection,
            contentKey = { it::class },
            transitionSpec = InamiMotion.current.crossfade(),
            label = "youtubeMusicAccount",
        ) { state -> AccountCard(state, actions) }
    }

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
    connection: YouTubeMusicConnection,
    autoDownload: YouTubeMusicAutoDownloadState,
    actions: YouTubeMusicSettingsActions,
) {
    val connected = connection is YouTubeMusicConnection.Connected
    val hasFolder = !settings.downloadTreeUri.isNullOrBlank()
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AccountCard(connection: YouTubeMusicConnection, actions: YouTubeMusicSettingsActions) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (connection) {
        is YouTubeMusicConnection.Connected -> colors.primaryContainer to colors.onPrimaryContainer
        is YouTubeMusicConnection.Error -> colors.errorContainer to colors.onErrorContainer
        else -> colors.surfaceContainerHigh to colors.onSurface
    }
    Surface(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = container, contentColor = content) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(56.dp).background(
                        if (connection is YouTubeMusicConnection.Error) colors.error else colors.primary,
                        MaterialShapes.Cookie9Sided.toShape(),
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    when (connection) {
                        YouTubeMusicConnection.Loading -> LoadingIndicator(Modifier.size(36.dp), color = colors.onPrimary)
                        is YouTubeMusicConnection.Error -> Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = colors.onError)
                        else -> Icon(Icons.Rounded.PlayCircle, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(30.dp))
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when (connection) {
                            YouTubeMusicConnection.Disconnected -> "Link YouTube Music"
                            YouTubeMusicConnection.Loading -> "Loading your library…"
                            is YouTubeMusicConnection.Error -> "Couldn't reach your account"
                            is YouTubeMusicConnection.Connected -> "Account linked"
                        },
                        style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                    Text(
                        when (connection) {
                            YouTubeMusicConnection.Disconnected -> "Bring your playlists and liked songs into Inami."
                            YouTubeMusicConnection.Loading -> "Fetching playlists from YouTube Music."
                            is YouTubeMusicConnection.Error -> connection.message
                            is YouTubeMusicConnection.Connected -> connectedSummary(connection)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (connection is YouTubeMusicConnection.Connected && connection.isRefreshing) {
                    LoadingIndicator(Modifier.size(32.dp))
                }
            }

            if (connection is YouTubeMusicConnection.Connected) {
                val playlists = connection.library.playlists.take(PREVIEW_PLAYLISTS)
                if (playlists.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(0.dp)) {
                        items(playlists, key = { it.id }) { playlist ->
                            Column(Modifier.width(76.dp)) {
                                ArtworkImage(
                                    model = playlist.thumbnailUrl,
                                    contentDescription = null,
                                    modifier = Modifier.size(76.dp),
                                    shape = MaterialTheme.shapes.large,
                                    fallbackIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
                                )
                                Text(
                                    playlist.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }
                connection.refreshError?.let {
                    Text("Last refresh failed: $it", style = MaterialTheme.typography.bodySmall, color = colors.error)
                }
            }

            when (connection) {
                YouTubeMusicConnection.Disconnected -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val height = ButtonDefaults.MediumContainerHeight
                    Button(
                        onClick = {
                            haptic.quickClick()
                            actions.onBrowserLogin()
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = height),
                        shapes = ButtonDefaults.shapesFor(height),
                    ) {
                        Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
                        Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
                        Text("Log in with browser", style = ButtonDefaults.textStyleFor(height))
                    }
                    OutlinedButton(
                        onClick = {
                            haptic.quickClick()
                            actions.onCookieFile()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Use a cookies file instead")
                    }
                }
                YouTubeMusicConnection.Loading -> Unit
                is YouTubeMusicConnection.Error, is YouTubeMusicConnection.Connected -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            haptic.quickClick()
                            actions.onRefresh()
                        },
                        enabled = !(connection is YouTubeMusicConnection.Connected && connection.isRefreshing),
                        modifier = Modifier.weight(1f),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text(if (connection is YouTubeMusicConnection.Error) "Try again" else "Refresh")
                    }
                    OutlinedButton(
                        onClick = {
                            haptic.quickClick()
                            actions.onDisconnect()
                        },
                        modifier = Modifier.weight(1f),
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
                    ) {
                        Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Disconnect")
                    }
                }
            }
        }
    }
}

private fun connectedSummary(connection: YouTubeMusicConnection.Connected): String {
    val count = connection.library.playlists.size
    val playlists = if (count == 1) "1 playlist" else "$count playlists"
    val updated = connection.lastSuccessfulUpdateMillis.takeIf { it > 0L }?.let {
        DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
    }
    return if (updated != null) "$playlists · updated $updated" else playlists
}

private fun autoDownloadSubtitle(connected: Boolean, activity: AutoDownloadActivity, idle: String): String = when {
    !connected -> "Link your account first."
    activity is AutoDownloadActivity.Preparing -> activity.progressLabel()
    activity is AutoDownloadActivity.Undoing -> "Stopping downloads and removing copies…"
    else -> idle
}

private fun AutoDownloadActivity.Preparing.progressLabel(): String =
    "Preparing playlist ${done + 1} of $total…"

private const val PREVIEW_PLAYLISTS = 8

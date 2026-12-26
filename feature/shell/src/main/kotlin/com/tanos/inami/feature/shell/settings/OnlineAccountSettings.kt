package com.tanos.inami.feature.shell.settings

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
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.common.timeAgo
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.PlaylistArtworkFallback
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.OnlineService

class OnlineAccountActions(
    val onBrowserLogin: () -> Unit,
    val onCookieFile: () -> Unit,
    val onRefresh: () -> Unit,
    val onDisconnect: () -> Unit,
)

@Composable
internal fun OnlineAccountCard(
    service: OnlineService,
    connection: YouTubeMusicConnection,
    actions: OnlineAccountActions,
    intro: String,
) {
    Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) {
        AnimatedContent(
            targetState = connection,
            contentKey = { it::class },
            transitionSpec = InamiMotion.current.crossfade(),
            label = "onlineAccount",
        ) { state -> AccountCard(service, state, actions, intro) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AccountCard(
    service: OnlineService,
    connection: YouTubeMusicConnection,
    actions: OnlineAccountActions,
    intro: String,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (connection) {
        is YouTubeMusicConnection.Connected -> colors.primaryContainer to colors.onPrimaryContainer
        is YouTubeMusicConnection.Error -> colors.errorContainer to colors.onErrorContainer
        else -> colors.surfaceContainerHigh to colors.onSurface
    }
    Surface(modifier = Modifier.fillMaxWidth(), shape = cardShapes.extraLarge, color = container, contentColor = content) {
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
                        else -> Icon(
                            if (service == OnlineService.SPOTIFY) Icons.AutoMirrored.Rounded.QueueMusic else Icons.Rounded.PlayCircle,
                            contentDescription = null,
                            tint = colors.onPrimary,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when (connection) {
                            YouTubeMusicConnection.Disconnected -> stringResource(R.string.settings_sign_in_to, service.label)
                            YouTubeMusicConnection.Loading -> stringResource(R.string.settings_loading_your_library)
                            is YouTubeMusicConnection.Error -> stringResource(R.string.settings_couldnt_reach_your_account)
                            is YouTubeMusicConnection.Connected -> stringResource(R.string.settings_signed_in)
                        },
                        style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                    Text(
                        when (connection) {
                            YouTubeMusicConnection.Disconnected -> intro
                            YouTubeMusicConnection.Loading -> stringResource(R.string.settings_fetching_playlists_from, service.label)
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
                                    shape = InamiArtworkShapes.tile,
                                    fallbackIcon = { PlaylistArtworkFallback(iconSize = 32.dp) },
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
                    Text(stringResource(R.string.settings_last_refresh_failed, it), style = MaterialTheme.typography.bodySmall)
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
                        shapes = buttonShapesFor(height),
                    ) {
                        Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
                        Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
                        Text(stringResource(R.string.settings_sign_in), style = ButtonDefaults.textStyleFor(height))
                    }
                    TextButton(
                        onClick = {
                            haptic.quickClick()
                            actions.onCookieFile()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.settings_use_a_cookies_file_instead))
                    }
                }
                YouTubeMusicConnection.Loading -> Unit
                is YouTubeMusicConnection.Error, is YouTubeMusicConnection.Connected -> Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // A login that ran out can't be refreshed, so signing in again has to be right here.
                    if (connection is YouTubeMusicConnection.Error || (connection as? YouTubeMusicConnection.Connected)?.refreshError != null) {
                        Button(
                            onClick = {
                                haptic.quickClick()
                                actions.onBrowserLogin()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shapes = ButtonDefaults.shapes(),
                        ) { Text(stringResource(R.string.settings_sign_in_again)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            Text(if (connection is YouTubeMusicConnection.Error) stringResource(R.string.shell_try_again) else stringResource(R.string.settings_refresh))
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
                            Text(stringResource(R.string.settings_disconnect))
                        }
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
        timeAgo(it)
    }
    return if (updated != null) "$playlists · updated $updated" else playlists
}

private const val PREVIEW_PLAYLISTS = 8

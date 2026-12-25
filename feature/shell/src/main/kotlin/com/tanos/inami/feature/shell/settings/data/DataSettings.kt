package com.tanos.inami.feature.shell.settings.data

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.searchTargetModifier
import com.tanos.inami.model.AppSettings
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders

private const val OFFLINE_TITLE = "Offline mode"

@Composable
internal fun DataSettings(settings: AppSettings, viewModel: SettingsViewModel) {
    val providers = LocalProviders.current
    val hasStreaming = providers.supports(ProviderCapability.STREAM)
    val hasComments = providers.supports(ProviderCapability.COMMENTS)

    SettingsPlainItem { OfflineCard(settings.networking.offlineMode, viewModel::setOfflineMode) }

    if (hasStreaming || hasComments) SettingsSubheader("What Inami loads by itself")
    if (hasStreaming) {
        SwitchRow(
            title = "Preload upcoming online songs",
            subtitle = "The next song starts without a wait. Uses data for songs you may skip.",
            checked = settings.networking.onlineSongPreloadingEnabled,
            onCheckedChange = viewModel::setOnlineSongPreloadingEnabled,
        )
        SwitchRow(
            title = "Show missing album songs",
            subtitle = "Checks albums for songs you don't have",
            checked = settings.findMissingAlbumSongs,
            onCheckedChange = viewModel::setFindMissingAlbumSongs,
        )
    }
    if (hasComments) {
        SwitchRow(
            title = "Automatic comment fetching",
            subtitle = "Comments are there as soon as an online song starts",
            checked = settings.networking.automaticCommentFetchEnabled,
            onCheckedChange = viewModel::setAutomaticCommentFetchEnabled,
        )
        SwitchRow(
            title = "Comment profile pictures",
            subtitle = if (settings.networking.commentProfilePicturesEnabled) "Pictures next to comments" else "Initials instead of pictures",
            checked = settings.networking.commentProfilePicturesEnabled,
            onCheckedChange = viewModel::setCommentProfilePicturesEnabled,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OfflineCard(offline: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val container by animateColorAsState(
        if (offline) colors.primaryContainer else colors.surfaceContainer,
        InamiMotion.current.effects(),
        label = "offlineContainer",
    )
    val content by animateColorAsState(
        if (offline) colors.onPrimaryContainer else colors.onSurface,
        InamiMotion.current.effects(),
        label = "offlineContent",
    )
    val shape = MaterialTheme.shapes.extraLarge
    Surface(
        shape = shape,
        color = container,
        contentColor = content,
        modifier = Modifier
            .fillMaxWidth()
            .then(searchTargetModifier(OFFLINE_TITLE, shape, onCard = true))
            .clip(shape)
            .toggleable(value = offline, role = Role.Switch) {
                haptic.toggleSwitch()
                onChange(it)
            },
    ) {
        Row(
            Modifier.padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (offline) Icons.Rounded.CloudOff else Icons.Rounded.Cloud, contentDescription = null, modifier = Modifier.size(40.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(OFFLINE_TITLE, style = MaterialTheme.typography.headlineSmallEmphasized)
                Text(
                    if (offline) {
                        "Inami uses no internet at all. Your own music, downloads and saved covers still work."
                    } else {
                        "Turn on to use no internet at all. Your own music and downloads keep working."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            InamiSwitch(checked = offline, onCheckedChange = null)
        }
    }
}

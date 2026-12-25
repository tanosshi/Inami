package com.tanos.inami.feature.shell.settings.data

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.SettingsExplainer
import com.tanos.inami.feature.shell.settings.SettingsItemRole
import com.tanos.inami.feature.shell.settings.SettingsPlainItem
import com.tanos.inami.feature.shell.settings.SettingsSubheader
import com.tanos.inami.feature.shell.settings.SettingsViewModel
import com.tanos.inami.feature.shell.settings.SwitchRow
import com.tanos.inami.feature.shell.settings.searchTargetModifier
import com.tanos.inami.feature.shell.settings.settingsRole
import com.tanos.inami.model.AppSettings
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders

private const val OFFLINE_TITLE = "Offline mode"
internal const val DATA_SAVER_TITLE = "Data saver"
private const val PAUSED_BY_SAVER = "Paused by Data saver until you're on Wi-Fi"

@Composable
internal fun DataSettings(settings: AppSettings, viewModel: SettingsViewModel) {
    val providers = LocalProviders.current
    val hasStreaming = providers.supports(ProviderCapability.STREAM)
    val hasComments = providers.supports(ProviderCapability.COMMENTS)

    val networking = settings.networking

    SettingsPlainItem { OfflineCard(networking.offlineMode, viewModel::setOfflineMode) }
    SwitchRow(
        title = DATA_SAVER_TITLE,
        subtitle = when {
            !networking.dataSaver -> stringResource(R.string.settings_uses_far_less_mobile_data)
            networking.savingData && !networking.isOffline -> stringResource(R.string.settings_saving_data_now)
            else -> stringResource(R.string.settings_starts_by_itself_when_you_leave_wi)
        },
        checked = networking.dataSaver,
        onCheckedChange = viewModel::setDataSaver,
    )
    AnimatedVisibility(
        visible = networking.dataSaver,
        enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
        exit = fadeOut(InamiMotion.current.fastEffects()) + shrinkVertically(InamiMotion.current.spatial()),
        modifier = Modifier.settingsRole(SettingsItemRole.ATTACHED),
    ) {
        SettingsExplainer(
            dataSaverSummary(
                streams = hasStreaming,
                youTube = providers.has(ProviderIds.YOUTUBE),
                soulseek = settings.soulseekStreamingEnabled,
            ),
        )
    }

    if (hasStreaming || hasComments) SettingsSubheader(stringResource(R.string.settings_what_inami_loads_by_itself))
    if (hasStreaming) {
        SwitchRow(
            title = stringResource(R.string.settings_preload_upcoming_online_songs),
            subtitle = if (networking.savingData) PAUSED_BY_SAVER else stringResource(R.string.settings_the_next_song_starts_without_a_wait),
            checked = networking.onlineSongPreloadingEnabled,
            onCheckedChange = viewModel::setOnlineSongPreloadingEnabled,
        )
        SwitchRow(
            title = stringResource(R.string.settings_show_missing_album_songs),
            subtitle = stringResource(R.string.settings_checks_albums_for_songs_you_dont_have),
            checked = settings.findMissingAlbumSongs,
            onCheckedChange = viewModel::setFindMissingAlbumSongs,
        )
    }
    if (hasComments) {
        SwitchRow(
            title = stringResource(R.string.settings_automatic_comment_fetching),
            subtitle = if (networking.savingData) PAUSED_BY_SAVER else stringResource(R.string.settings_comments_are_there_as_soon_as_an),
            checked = networking.automaticCommentFetchEnabled,
            onCheckedChange = viewModel::setAutomaticCommentFetchEnabled,
        )
        SwitchRow(
            title = stringResource(R.string.settings_comment_profile_pictures),
            subtitle = when {
                networking.savingData -> PAUSED_BY_SAVER
                networking.commentProfilePicturesEnabled -> stringResource(R.string.settings_pictures_next_to_comments)
                else -> stringResource(R.string.settings_initials_instead_of_pictures)
            },
            checked = networking.commentProfilePicturesEnabled,
            onCheckedChange = viewModel::setCommentProfilePicturesEnabled,
        )
    }
}

/** What the saver really does with the sources that are installed, one sentence each. */
internal fun dataSaverSummary(streams: Boolean, youTube: Boolean, soulseek: Boolean): String = listOfNotNull(
    "On mobile data, covers you haven't seen yet wait for Wi-Fi.",
    "Songs you already streamed play from your phone, and nothing loads ahead.".takeIf { streams },
    "YouTube songs come in a smaller size.".takeIf { youTube },
    "Nothing streams from Soulseek.".takeIf { soulseek },
).joinToString(" ")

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
                        stringResource(R.string.settings_inami_uses_no_internet_at_all_your)
                    } else {
                        stringResource(R.string.settings_turn_on_to_use_no_internet_at)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            InamiSwitch(checked = offline, onCheckedChange = null)
        }
    }
}

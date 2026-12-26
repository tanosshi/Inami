package com.tanos.inami.feature.shell.settings

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationAdd
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.ambience.AmbienceTileService
import com.tanos.inami.ambience.R as AmbienceR
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.player.ambience.AmbiencePanel
import com.tanos.inami.feature.player.ambience.AmbienceViewModel
import com.tanos.inami.feature.player.ambience.SleepSheet
import com.tanos.inami.feature.shell.R

@Composable
internal fun AmbienceCategoryContent(
    onOpenNotificationStyle: () -> Unit,
    viewModel: AmbienceViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val inPlayer by viewModel.inPlayer.collectAsStateWithLifecycle()
    val context = LocalContext.current

    AmbiencePanel(
        viewModel = viewModel,
        modifier = Modifier
            .settingsRole(SettingsItemRole.PLAIN)
            .fillMaxWidth()
            .padding(bottom = 8.dp),
    )
    var sleeping by rememberSaveable { mutableStateOf(false) }
    SettingsNavigationRow(
        icon = Icons.Rounded.Bedtime,
        title = stringResource(R.string.settings_fall_asleep),
        subtitle = stringResource(R.string.settings_pick_a_sound_and_when_it_fades),
        onClick = { sleeping = true },
    )
    if (sleeping) SleepSheet(onDismiss = { sleeping = false })
    SettingsSubheader(stringResource(R.string.settings_playback))
        SwitchRow(
            title = stringResource(R.string.settings_keep_playing_with_media),
            subtitle = stringResource(R.string.settings_quieter_under_music_and_videos),
            checked = settings.keepPlayingWithMedia,
            onCheckedChange = { checked -> viewModel.update { it.copy(keepPlayingWithMedia = checked) } },
            icon = Icons.Rounded.Headphones,
        )
        SwitchRow(
            title = stringResource(R.string.settings_stop_when_locked),
            subtitle = stringResource(R.string.settings_turn_off_when_the_screen_goes_dark),
            checked = settings.stopWhenLocked,
            onCheckedChange = { checked -> viewModel.update { it.copy(stopWhenLocked = checked) } },
            icon = Icons.Rounded.Lock,
        )

        SettingsSubheader(stringResource(R.string.shell_quick_access))
        QuickSettingsTileRow(context)
        SwitchRow(
            title = stringResource(R.string.settings_player_button),
            subtitle = stringResource(R.string.settings_on_the_now_playing_screen),
            checked = inPlayer,
            onCheckedChange = viewModel::setInPlayer,
            icon = Icons.Rounded.PlayCircle,
        )
        SwitchRow(
            title = stringResource(R.string.settings_media_card),
            subtitle = stringResource(R.string.settings_controls_when_no_music_plays),
            checked = settings.mediaCard,
            onCheckedChange = { checked -> viewModel.update { it.copy(mediaCard = checked) } },
            icon = Icons.Rounded.Notifications,
        )
        AmbienceLinkRow(
            icon = Icons.Rounded.NotificationAdd,
            title = stringResource(R.string.settings_music_notification_button),
            subtitle = stringResource(R.string.settings_set_it_up_in_notification_style),
            trailing = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            onClick = onOpenNotificationStyle,
        )

    Text(
        stringResource(R.string.settings_rain_ocean_and_stream_are_cc0_field),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .settingsRole(SettingsItemRole.PLAIN)
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 12.dp),
    )
}

@Composable
private fun QuickSettingsTileRow(context: Context) {
    var added by remember { mutableStateOf<Boolean?>(null) }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AmbienceLinkRow(
            icon = Icons.Rounded.DashboardCustomize,
            title = stringResource(R.string.settings_quick_settings_tile),
            subtitle = when (added) {
                true -> stringResource(R.string.settings_added_to_quick_settings)
                false -> stringResource(R.string.settings_not_added_tap_to_try_again)
                null -> stringResource(R.string.settings_tap_to_add)
            },
            trailing = if (added == true) Icons.Rounded.Check else Icons.Rounded.Add,
            onClick = { requestAddTile(context) { added = it } },
        )
    } else {
        AmbienceLinkRow(
            icon = Icons.Rounded.DashboardCustomize,
            title = stringResource(R.string.settings_quick_settings_tile),
            subtitle = stringResource(R.string.settings_edit_quick_settings_and_drag_ambience_in),
            trailing = null,
            onClick = null,
        )
    }
}

@Composable
private fun AmbienceLinkRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailing: ImageVector?,
    onClick: (() -> Unit)?,
) {
    val haptic = LocalHapticController.current
    val surface = rememberSettingsCardSurface()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, MaterialTheme.colorScheme.surfaceContainer, cardShapes.small)
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = surface.interactionSource, indication = LocalIndication.current) {
                        haptic.quickClick()
                        onClick()
                    }
                } else {
                    Modifier
                },
            )
            .settingsCardPadding(surface),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsRowIcon(title = title, icon = icon)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) {
            Icon(trailing, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Android only lets apps ask for this since version 13. */
@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
internal val canAddAmbienceTile = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

internal fun requestAddTile(context: Context, onResult: (Boolean) -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val statusBar = context.getSystemService(StatusBarManager::class.java) ?: return
    statusBar.requestAddTileService(
        ComponentName(context, AmbienceTileService::class.java),
        context.getString(AmbienceR.string.ambience_tile_label),
        Icon.createWithResource(context, AmbienceR.drawable.ic_ambience),
        ContextCompat.getMainExecutor(context),
    ) { code ->
        onResult(
            code == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                code == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED,
        )
    }
}

package com.tanos.inami.feature.shell.settings

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import com.tanos.inami.designsystem.LocalHapticController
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.ambience.AmbienceTileService
import com.tanos.inami.feature.player.ambience.AmbiencePanel
import com.tanos.inami.feature.player.ambience.AmbienceViewModel
import com.tanos.inami.ambience.R as AmbienceR
import com.tanos.inami.feature.player.ambience.SleepSheet

@Composable
internal fun AmbienceCategoryContent(
    onOpenNotificationStyle: () -> Unit,
    viewModel: AmbienceViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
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
        title = "Fall asleep",
        subtitle = "Pick a sound and when it fades out",
        onClick = { sleeping = true },
    )
    if (sleeping) SleepSheet(onDismiss = { sleeping = false })
    SettingsSubheader("Playback")
        SwitchRow(
            title = "Keep playing with media",
            subtitle = "Quieter under music and videos",
            checked = settings.keepPlayingWithMedia,
            onCheckedChange = { checked -> viewModel.update { it.copy(keepPlayingWithMedia = checked) } },
            icon = Icons.Rounded.Headphones,
        )
        SwitchRow(
            title = "Stop when locked",
            subtitle = "Turn off when the screen goes dark",
            checked = settings.stopWhenLocked,
            onCheckedChange = { checked -> viewModel.update { it.copy(stopWhenLocked = checked) } },
            icon = Icons.Rounded.Lock,
        )

        SettingsSubheader("Quick access")
        QuickSettingsTileRow(context)
        SwitchRow(
            title = "Player button",
            subtitle = "On the now-playing screen",
            checked = settings.showInPlayer,
            onCheckedChange = { checked -> viewModel.update { it.copy(showInPlayer = checked) } },
            icon = Icons.Rounded.PlayCircle,
        )
        SwitchRow(
            title = "Media card",
            subtitle = "Controls when no music plays",
            checked = settings.mediaCard,
            onCheckedChange = { checked -> viewModel.update { it.copy(mediaCard = checked) } },
            icon = Icons.Rounded.Notifications,
        )
        AmbienceLinkRow(
            icon = Icons.Rounded.NotificationAdd,
            title = "Music notification button",
            subtitle = "Set it up in Notification style",
            trailing = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            onClick = onOpenNotificationStyle,
        )

    Text(
        "Rain, ocean and stream are CC0 field recordings from Freesound by speakwithanimals, pblzr, be-steele, " +
            "SKrafft and klau78. The noises are generated for Inami.",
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
            title = "Quick Settings tile",
            subtitle = when (added) {
                true -> "Added to Quick Settings"
                false -> "Not added · tap to try again"
                null -> "Tap to add"
            },
            trailing = if (added == true) Icons.Rounded.Check else Icons.Rounded.Add,
            onClick = { requestAddTile(context) { added = it } },
        )
    } else {
        AmbienceLinkRow(
            icon = Icons.Rounded.DashboardCustomize,
            title = "Quick Settings tile",
            subtitle = "Edit Quick Settings and drag Ambience in",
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
            .settingsCardSurface(surface, MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.small)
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

package com.tanos.inami.feature.shell.settings

import androidx.compose.ui.res.stringResource
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.role
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.activity.activityMuteSummary
import com.tanos.inami.feature.shell.activity.rememberActivityMuted
import com.tanos.inami.model.AppSettings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.ActivityIndicatorStyle

/** How downloads, scans and other running tasks show; while they are muted, this is where to bring them back. */
@Composable
internal fun RunningTasksSettings(settings: AppSettings, viewModel: SettingsViewModel) {
    val mutedUntil = settings.activityIndicatorMutedUntilMs
    ActivityIndicatorStyleCard(selected = settings.activityIndicatorStyle, onSelect = viewModel::setActivityIndicatorStyle)
    if (rememberActivityMuted(mutedUntil)) {
        SettingsActionRow(
            title = stringResource(R.string.settings_running_tasks_are_muted),
            subtitle = activityMuteSummary(mutedUntil),
            actionLabel = stringResource(R.string.settings_unmute),
            onClick = { viewModel.setActivityIndicatorMutedUntil(0L) },
        )
    }
}

@Composable
private fun ActivityIndicatorStyleCard(selected: ActivityIndicatorStyle, onSelect: (ActivityIndicatorStyle) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(
            title = stringResource(R.string.settings_show_running_tasks),
            subtitle = stringResource(R.string.settings_how_downloads_scans_and_imports_show),
        )
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ActivityIndicatorStyle.entries.forEach { style ->
                ActivityIndicatorTile(
                    style = style,
                    selected = style == selected,
                    onClick = { onSelect(style) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ActivityIndicatorTile(
    style: ActivityIndicatorStyle,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val container by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        motion.effects(),
        label = "activityTileContainer",
    )
    val content by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        motion.effects(),
        label = "activityTileContent",
    )
    val corner by animateDpAsState(if (selected) 12.dp else 20.dp, motion.fastSpatial(), label = "activityTileCorner")
    val shape = RoundedCornerShape(corner)
    Column(
        modifier = modifier
            .clip(shape)
            .background(container, shape)
            .selectable(selected = selected, role = Role.RadioButton) {
                if (!selected) {
                    haptic.quickClick()
                    onClick()
                }
            }
            .padding(vertical = 16.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.height(36.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
            ActivityIndicatorSample(style = style, color = content)
        }
        Text(
            when (style) {
                ActivityIndicatorStyle.FLOATING_BUTTON -> stringResource(R.string.settings_button)
                ActivityIndicatorStyle.PILL_AND_SHEET -> stringResource(R.string.settings_pill)
                ActivityIndicatorStyle.MINI_PLAYER_STRIP -> stringResource(R.string.settings_strip)
            },
            style = MaterialTheme.typography.labelLarge,
            color = content,
        )
    }
}

@Composable
private fun ActivityIndicatorSample(style: ActivityIndicatorStyle, color: Color) {
    when (style) {
        ActivityIndicatorStyle.FLOATING_BUTTON -> Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(color.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(16.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(color),
            )
        }
        ActivityIndicatorStyle.PILL_AND_SHEET -> Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(color.copy(alpha = 0.16f))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.settings_2_running), style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
        }
        ActivityIndicatorStyle.MINI_PLAYER_STRIP -> Column(
            modifier = Modifier.fillMaxWidth(0.8f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Box(Modifier.weight(2f).height(4.dp).clip(RoundedCornerShape(999.dp)).background(color))
                Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(999.dp)).background(color.copy(alpha = 0.5f)))
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(18.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(color.copy(alpha = 0.16f)),
            )
        }
    }
}

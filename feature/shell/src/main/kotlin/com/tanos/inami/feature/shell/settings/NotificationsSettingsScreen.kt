package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.NotificationPlayerAction
import com.tanos.inami.model.withNotificationAction
import com.tanos.inami.model.NotificationSmallIcon
import com.tanos.inami.model.normalizeNotificationPlayerActions
import com.tanos.inami.playback.session.smallIconRes

private const val MAX_ACTIONS = 4

@Composable
fun NotificationsSettingsRoute(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    LazyColumn(
        modifier = modifier.scrollTopFade(listState, contentPadding.calculateTopPadding()),
        state = listState,
        contentPadding = contentPadding,
    ) {
        item(key = "header") {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp)) {
                Text(stringResource(R.string.shell_notifications), style = MaterialTheme.typography.headlineMediumEmphasized)
                Text(
                    stringResource(R.string.settings_what_you_hear_about_and_how_the),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        item(key = "content") {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SettingsGroupedColumn {
                    NotificationsSettingsContent(
                        settings = settings,
                        viewModel = settingsViewModel,
                    )
                }
            }
        }
        item(key = "footer") { Spacer(Modifier.height(32.dp)) }
    }
}

@Composable
internal fun NotificationsCategoryContent(
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    NotificationsSettingsContent(
        settings = settings,
        viewModel = settingsViewModel,
    )
}

@Composable
private fun NotificationsSettingsContent(
    settings: AppSettings,
    viewModel: SettingsViewModel,
) {
    SettingsFeatureLine(FeatureId.NOTIFICATIONS)
    NotificationKindRows()
    SettingsSubheader(stringResource(R.string.settings_notification_buttons))
    SettingsNote(stringResource(R.string.settings_of_shown_around_play_and_pause, settings.notificationPlayerActions.size, MAX_ACTIONS))
    NotificationButtonsEditor(
        actions = settings.notificationPlayerActions,
        onActionsChange = viewModel::setNotificationPlayerActions,
    )
    SettingsSubheader(stringResource(R.string.settings_notification_icon))
    NotificationIconPicker(selected = settings.notificationSmallIcon, onSelect = viewModel::setNotificationSmallIcon)
    SettingsSubheader(stringResource(R.string.settings_inside_inami))
    RunningTasksSettings(settings, viewModel)
}

@Composable
private fun NotificationIconPicker(
    selected: NotificationSmallIcon,
    onSelect: (NotificationSmallIcon) -> Unit,
) {
    Column(
        modifier = Modifier.settingsRole(SettingsItemRole.PLAIN),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        NotificationSmallIcon.entries.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { icon ->
                    NotificationIconOption(
                        icon = icon,
                        selected = icon == selected,
                        onSelect = { onSelect(icon) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NotificationIconOption(
    icon: NotificationSmallIcon,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val container by animateColorAsState(
        if (selected) colors.primaryContainer else colors.surfaceContainer,
        motion.effects(),
        label = "notificationIconContainer",
    )
    val corner by animateDpAsState(
        if (selected) 28.dp else 20.dp,
        motion.tuned(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "notificationIconCorner",
    )
    Surface(
        onClick = {
            if (selected) return@Surface
            haptic.successPulse()
            onSelect()
        },
        modifier = modifier.semantics {
            contentDescription = "${icon.label} notification icon"
            this.selected = selected
        },
        shape = cardShape(corner),
        color = container,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(contentAlignment = Alignment.TopEnd) {
                Icon(
                    painter = painterResource(icon.smallIconRes()),
                    contentDescription = null,
                    tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    modifier = Modifier.size(28.dp),
                )
                if (selected) {
                    Box(
                        Modifier.size(16.dp).background(colors.primary, badgeShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = colors.onPrimary,
                            modifier = Modifier.size(11.dp),
                        )
                    }
                }
            }
            Text(
                text = icon.label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun NotificationButtonsEditor(
    actions: List<NotificationPlayerAction>,
    onActionsChange: (List<NotificationPlayerAction>) -> Unit,
) {
    val enabled = normalizeNotificationPlayerActions(actions)
    val available = NotificationPlayerAction.entries.filterNot(enabled::contains)
    val update: (List<NotificationPlayerAction>) -> Unit = { onActionsChange(normalizeNotificationPlayerActions(it)) }
    enabled.forEachIndexed { index, action ->
        SelectedActionRow(
            action = action,
            canMoveUp = index > 0,
            canMoveDown = index < enabled.lastIndex,
            canRemove = enabled.size > 1,
            onMoveUp = { update(enabled.moved(index, index - 1)) },
            onMoveDown = { update(enabled.moved(index, index + 1)) },
            onRemove = { update(enabled - action) },
        )
    }
    if (available.isNotEmpty()) {
        SettingsSubheader(if (enabled.size >= MAX_ACTIONS) stringResource(R.string.settings_remove_one_to_add_another) else stringResource(R.string.settings_more_buttons))
        available.forEach { action ->
            AvailableActionRow(
                action = action,
                enabled = enabled.size < MAX_ACTIONS,
                onAdd = { update(enabled.withNotificationAction(action)) },
            )
        }
    }
}

@Composable
private fun SelectedActionRow(
    action: NotificationPlayerAction,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    canRemove: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val surface = rememberSettingsCardSurface()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, colors.surfaceContainer, cardShape(28.dp))
            .settingsCardPadding(surface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(40.dp).background(colors.primaryContainer, cardShapes.large),
            contentAlignment = Alignment.Center,
        ) {
            Icon(action.icon(), contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(action.label(), style = MaterialTheme.typography.titleMedium)
            Text(action.description(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        RowIconButton(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.settings_move_up, action.label()), canMoveUp) {
            haptic.quickClick()
            onMoveUp()
        }
        RowIconButton(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.settings_move_down, action.label()), canMoveDown) {
            haptic.quickClick()
            onMoveDown()
        }
        RowIconButton(Icons.Rounded.RemoveCircleOutline, stringResource(R.string.shell_remove, action.label()), canRemove) {
            haptic.quickClick()
            onRemove()
        }
    }
}

@Composable
private fun AvailableActionRow(
    action: NotificationPlayerAction,
    enabled: Boolean,
    onAdd: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val surface = rememberSettingsCardSurface()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsCardSurface(surface, colors.surfaceContainerLow, cardShape(28.dp))
            .settingsCardPadding(surface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(40.dp).background(colors.secondaryContainer, badgeShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(action.icon(), contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(action.label(), style = MaterialTheme.typography.titleMedium)
            Text(action.description(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        FilledTonalIconButton(
            onClick = {
                haptic.successPulse()
                onAdd()
            },
            enabled = enabled,
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.settings_add, action.label()))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RowIconButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        shapes = IconButtonDefaults.shapes(),
        modifier = Modifier.size(36.dp),
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(20.dp))
    }
}

private fun List<NotificationPlayerAction>.moved(from: Int, to: Int): List<NotificationPlayerAction> =
    toMutableList().apply { add(to, removeAt(from)) }

private fun NotificationPlayerAction.label(): String = when (this) {
    NotificationPlayerAction.SHUFFLE -> "Shuffle"
    NotificationPlayerAction.PREVIOUS -> "Back"
    NotificationPlayerAction.STOP -> "Stop"
    NotificationPlayerAction.NEXT -> "Forward"
    NotificationPlayerAction.AUTOPLAY -> "Repeat"
    NotificationPlayerAction.AMBIENCE -> "Ambience"
    NotificationPlayerAction.SEEK_BACK -> "Back 10 s"
    NotificationPlayerAction.SEEK_FORWARD -> "Forward 10 s"
}

private fun NotificationPlayerAction.description(): String = when (this) {
    NotificationPlayerAction.SHUFFLE -> "Toggle shuffled playback"
    NotificationPlayerAction.PREVIOUS -> "Go to the previous song"
    NotificationPlayerAction.STOP -> "Stop playback"
    NotificationPlayerAction.NEXT -> "Go to the next song"
    NotificationPlayerAction.AUTOPLAY -> "Repeat all, one song or nothing"
    NotificationPlayerAction.AMBIENCE -> "Turn background sounds on or off"
    NotificationPlayerAction.SEEK_BACK -> "Go back a little in the song"
    NotificationPlayerAction.SEEK_FORWARD -> "Go ahead a little in the song"
}

private fun NotificationPlayerAction.icon(): ImageVector = when (this) {
    NotificationPlayerAction.SHUFFLE -> Icons.Rounded.Shuffle
    NotificationPlayerAction.PREVIOUS -> Icons.Rounded.SkipPrevious
    NotificationPlayerAction.STOP -> Icons.Rounded.Close
    NotificationPlayerAction.NEXT -> Icons.Rounded.SkipNext
    NotificationPlayerAction.AUTOPLAY -> Icons.Rounded.Repeat
    NotificationPlayerAction.AMBIENCE -> Icons.Rounded.Waves
    NotificationPlayerAction.SEEK_BACK -> Icons.Rounded.Replay10
    NotificationPlayerAction.SEEK_FORWARD -> Icons.Rounded.Forward10
}

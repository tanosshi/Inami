package com.tanos.inami.feature.shell.settings

import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.model.NotificationPlayerAction
import com.tanos.inami.model.normalizeNotificationPlayerActions

private const val MAX_ACTIONS = 4

@Composable
fun NotificationStyleRoute(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    NotificationStyleScreen(
        actions = settings.notificationPlayerActions,
        onActionsChanged = settingsViewModel::setNotificationPlayerActions,
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

@Composable
private fun NotificationStyleScreen(
    actions: List<NotificationPlayerAction>,
    onActionsChanged: (List<NotificationPlayerAction>) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val haptic = LocalHapticController.current
    val enabled = normalizeNotificationPlayerActions(actions)
    val available = NotificationPlayerAction.entries.filterNot(enabled::contains)
    val full = enabled.size >= MAX_ACTIONS
    val listState = rememberLazyListState()
    val update: (List<NotificationPlayerAction>) -> Unit = { onActionsChanged(normalizeNotificationPlayerActions(it)) }

    LazyColumn(
        modifier = modifier.scrollTopFade(listState, contentPadding.calculateTopPadding()),
        state = listState,
        contentPadding = contentPadding,
    ) {
        item(key = "header") {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp)) {
                Text("Notification player", style = MaterialTheme.typography.headlineMediumEmphasized)
                Text(
                    "Up to four buttons, shown around play and pause",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(20.dp))
                NotificationPreview(enabled)
            }
        }

        item(key = "selected-header") {
            SectionHeader(
                title = "In the notification",
                trailing = "${enabled.size} of $MAX_ACTIONS",
                modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
            )
        }
        itemsIndexed(enabled, key = { _, action -> "on-${action.name}" }) { index, action ->
            SelectedActionRow(
                action = action,
                first = index == 0,
                last = index == enabled.lastIndex,
                canMoveLeft = index > 0,
                canMoveRight = index < enabled.lastIndex,
                canRemove = enabled.size > 1,
                onMoveLeft = {
                    haptic.quickClick()
                    update(enabled.moved(index, index - 1))
                },
                onMoveRight = {
                    haptic.quickClick()
                    update(enabled.moved(index, index + 1))
                },
                onRemove = {
                    haptic.quickClick()
                    update(enabled - action)
                },
                modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
            )
        }

        if (available.isNotEmpty()) {
            item(key = "available-header") {
                SectionHeader(
                    title = "More buttons",
                    trailing = if (full) "Remove one to add another" else null,
                    modifier = Modifier.padding(top = 20.dp).animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                )
            }
            itemsIndexed(available, key = { _, action -> "off-${action.name}" }) { index, action ->
                AvailableActionRow(
                    action = action,
                    first = index == 0,
                    last = index == available.lastIndex,
                    enabled = !full,
                    onAdd = {
                        haptic.successPulse()
                        update(enabled + action)
                    },
                    modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                )
            }
        }

        item(key = "footer") { Spacer(Modifier.height(32.dp)) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NotificationPreview(actions: List<NotificationPlayerAction>) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    Surface(
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = "Preview: " + actions.joinToString { it.label() }
        },
        shape = MaterialTheme.shapes.extraLargeIncreased,
        color = colors.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(56.dp).background(colors.tertiaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.MusicNote, null, tint = colors.onTertiaryContainer, modifier = Modifier.size(28.dp))
                }
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(
                        "The Disappearance",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text("Hatsune Miku", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                Text("Inami", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
            LinearWavyProgressIndicator(progress = { 0.42f }, modifier = Modifier.fillMaxWidth())
            AnimatedContent(
                targetState = actions,
                transitionSpec = {
                    (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.92f)) togetherWith
                        fadeOut(motion.fastEffects())
                },
                label = "notificationPreviewButtons",
            ) { shown ->
                val leftCount = shown.size - shown.size / 2
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    shown.take(leftCount).forEach { PreviewButton(it) }
                    Box(
                        Modifier.size(60.dp).background(colors.primary, MaterialShapes.Cookie9Sided.toShape()),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Pause, null, tint = colors.onPrimary, modifier = Modifier.size(28.dp))
                    }
                    shown.drop(leftCount).forEach { PreviewButton(it) }
                }
            }
        }
    }
}

@Composable
private fun PreviewButton(action: NotificationPlayerAction) {
    Box(
        Modifier.size(44.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(action.icon(), null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun SectionHeader(title: String, trailing: String?, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun groupedShape(first: Boolean, last: Boolean): RoundedCornerShape {
    val outer = 28.dp
    val inner = 8.dp
    val top by animateDpAsState(if (first) outer else inner, InamiMotion.current.spatial(), label = "groupTop")
    val bottom by animateDpAsState(if (last) outer else inner, InamiMotion.current.spatial(), label = "groupBottom")
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SelectedActionRow(
    action: NotificationPlayerAction,
    first: Boolean,
    last: Boolean,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    canRemove: Boolean,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 2.dp).fillMaxWidth(),
        shape = groupedShape(first, last),
        color = colors.surfaceContainer,
    ) {
        Row(
            Modifier.heightIn(min = 72.dp).padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(44.dp).background(colors.primaryContainer, MaterialShapes.Cookie4Sided.toShape()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(action.icon(), null, tint = colors.onPrimaryContainer, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(action.label(), style = MaterialTheme.typography.titleMedium)
                Text(
                    action.description(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            RowIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Move ${action.label()} left", canMoveLeft, onMoveLeft)
            RowIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Move ${action.label()} right", canMoveRight, onMoveRight)
            RowIconButton(Icons.Rounded.RemoveCircleOutline, "Remove ${action.label()}", canRemove, onRemove)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RowIconButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        shapes = IconButtonDefaults.shapes(),
        modifier = Modifier.size(40.dp),
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(22.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AvailableActionRow(
    action: NotificationPlayerAction,
    first: Boolean,
    last: Boolean,
    enabled: Boolean,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val iconContainer by animateColorAsState(
        if (enabled) colors.secondaryContainer else colors.surfaceContainerHighest,
        InamiMotion.current.effects(),
        label = "availableIcon",
    )
    Surface(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 2.dp)
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onAdd),
        shape = groupedShape(first, last),
        color = colors.surfaceContainerLow,
    ) {
        Row(
            Modifier
                .heightIn(min = 68.dp)
                .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp)
                .alpha(if (enabled) 1f else 0.6f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp).background(iconContainer, CircleShape), contentAlignment = Alignment.Center) {
                Icon(action.icon(), null, tint = colors.onSecondaryContainer, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(action.label(), style = MaterialTheme.typography.titleMedium)
                Text(action.description(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            InamiTooltip("Add ${action.label()}") {
                FilledTonalIconButton(
                    onClick = onAdd,
                    enabled = enabled,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add ${action.label()}")
                }
            }
        }
    }
}

private fun List<NotificationPlayerAction>.moved(from: Int, to: Int): List<NotificationPlayerAction> =
    toMutableList().apply { add(to, removeAt(from)) }

private fun NotificationPlayerAction.label(): String = when (this) {
    NotificationPlayerAction.SHUFFLE -> "Shuffle"
    NotificationPlayerAction.PREVIOUS -> "Back"
    NotificationPlayerAction.STOP -> "Stop"
    NotificationPlayerAction.NEXT -> "Forward"
    NotificationPlayerAction.AUTOPLAY -> "Autoplay"
    NotificationPlayerAction.AMBIENCE -> "Ambience"
}

private fun NotificationPlayerAction.description(): String = when (this) {
    NotificationPlayerAction.SHUFFLE -> "Toggle shuffled playback"
    NotificationPlayerAction.PREVIOUS -> "Go to the previous song"
    NotificationPlayerAction.STOP -> "Stop playback"
    NotificationPlayerAction.NEXT -> "Go to the next song"
    NotificationPlayerAction.AUTOPLAY -> "Cycle autoplay off, on, and loop one"
    NotificationPlayerAction.AMBIENCE -> "Turn background sounds on or off"
}

private fun NotificationPlayerAction.icon(): ImageVector = when (this) {
    NotificationPlayerAction.SHUFFLE -> Icons.Rounded.Shuffle
    NotificationPlayerAction.PREVIOUS -> Icons.Rounded.SkipPrevious
    NotificationPlayerAction.STOP -> Icons.Rounded.Close
    NotificationPlayerAction.NEXT -> Icons.Rounded.SkipNext
    NotificationPlayerAction.AUTOPLAY -> Icons.Rounded.Repeat
    NotificationPlayerAction.AMBIENCE -> Icons.Rounded.Waves
}

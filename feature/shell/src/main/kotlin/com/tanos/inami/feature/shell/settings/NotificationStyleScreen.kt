package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.model.NotificationPlayerAction
import com.tanos.inami.model.normalizeNotificationPlayerActions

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
    val enabled = normalizeNotificationPlayerActions(actions)
    val ordered = enabled + NotificationPlayerAction.entries.filterNot(enabled::contains)
    val listState = rememberLazyListState()
    LazyColumn(
        modifier = modifier.scrollTopFade(listState, contentPadding.calculateTopPadding()),
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text("Notification player", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Choose up to four actions. Their order is their left-to-right notification position.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                NotificationPreview(enabled)
            }
        }
        items(ordered, key = { it.name }) { action ->
            val checked = action in enabled
            val index = enabled.indexOf(action)
            Surface(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .fillMaxWidth()
                    .clickable(enabled = checked || enabled.size < 4) {
                        val updated = if (checked) enabled - action else enabled + action
                        onActionsChanged(normalizeNotificationPlayerActions(updated))
                    },
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(action.icon(), null, Modifier.size(24.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(action.label(), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            action.description(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (checked) {
                        IconButton(
                            enabled = index > 0,
                            onClick = { onActionsChanged(enabled.moved(index, index - 1)) },
                            shapes = IconButtonDefaults.shapes(),
                        ) { Icon(Icons.Default.KeyboardArrowUp, "Move left") }
                        IconButton(
                            enabled = index in 0 until enabled.lastIndex,
                            onClick = { onActionsChanged(enabled.moved(index, index + 1)) },
                            shapes = IconButtonDefaults.shapes(),
                        ) { Icon(Icons.Default.KeyboardArrowDown, "Move right") }
                    }
                    Checkbox(
                        checked = checked,
                        enabled = checked || enabled.size < 4,
                        onCheckedChange = {
                            val updated = if (checked) enabled - action else enabled + action
                            onActionsChanged(normalizeNotificationPlayerActions(updated))
                        },
                    )
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun NotificationPreview(actions: List<NotificationPlayerAction>) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Icon(Icons.Default.PlayArrow, null, Modifier.padding(12.dp).size(28.dp))
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("The Disappearance", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    Text("Hatsune Miku", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                actions.forEach { action -> Icon(action.icon(), action.label(), Modifier.size(25.dp)) }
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
}

private fun NotificationPlayerAction.description(): String = when (this) {
    NotificationPlayerAction.SHUFFLE -> "Toggle shuffled playback"
    NotificationPlayerAction.PREVIOUS -> "Go to the previous song"
    NotificationPlayerAction.STOP -> "Stop playback"
    NotificationPlayerAction.NEXT -> "Go to the next song"
    NotificationPlayerAction.AUTOPLAY -> "Cycle autoplay off, on, and loop one"
}

private fun NotificationPlayerAction.icon(): ImageVector = when (this) {
    NotificationPlayerAction.SHUFFLE -> Icons.Default.Shuffle
    NotificationPlayerAction.PREVIOUS -> Icons.Default.SkipPrevious
    NotificationPlayerAction.STOP -> Icons.Default.Close
    NotificationPlayerAction.NEXT -> Icons.Default.SkipNext
    NotificationPlayerAction.AUTOPLAY -> Icons.Default.Repeat
}

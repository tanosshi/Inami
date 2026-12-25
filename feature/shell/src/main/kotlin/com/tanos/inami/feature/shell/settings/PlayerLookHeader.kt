package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.connectedButtonShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.SavedPlayerLook

internal fun uniqueSavedName(name: String, saved: List<SavedPlayerLook>): String {
    val taken = saved.map { it.name }.toSet()
    var candidate = "$name copy"
    var index = 2
    while (candidate in taken) {
        candidate = "$name copy $index"
        index += 1
    }
    return candidate
}

@Composable
internal fun LookHeader(
    active: ActiveLook,
    edited: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    undoLabels: List<String>,
    comparing: Boolean,
    canCompare: Boolean,
    onCompare: (Boolean) -> Unit,
    playing: Boolean,
    longTitle: Boolean,
    noArtwork: Boolean,
    lyrics: Boolean,
    onUndo: () -> Unit,
    onUndoSteps: (Int) -> Unit,
    onRedo: () -> Unit,
    onRevert: () -> Unit,
    onTogglePlaying: () -> Unit,
    onToggleLongTitle: () -> Unit,
    onToggleArtwork: () -> Unit,
    onToggleLyrics: () -> Unit,
    onOpenGallery: () -> Unit,
    onSave: () -> Unit,
    onSaveAsNew: () -> Unit,
    onSwitchToSimple: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The look's name is the way into the gallery, so the name gets the room a separate button used to take.
            Column(
                Modifier
                    .weight(1f)
                    .clip(cardShapes.medium)
                    .clickable(onClickLabel = stringResource(R.string.settings_open_presets_and_saved_looks), role = Role.Button, onClick = onOpenGallery)
                    .padding(vertical = 4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        active.name(),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Icon(
                        Icons.Rounded.Bookmarks,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 6.dp).size(18.dp),
                    )
                }
                Text(
                    when {
                        comparing -> stringResource(R.string.settings_before_the_changes)
                        edited -> stringResource(R.string.settings_edited)
                        else -> stringResource(R.string.settings_applied)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (edited || comparing) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            FilledTonalIconButton(
                onClick = onSwitchToSimple,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = stringResource(R.string.settings_simple_editor),
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
            PreviewStateButton(
                playing = playing,
                longTitle = longTitle,
                noArtwork = noArtwork,
                lyrics = lyrics,
                onTogglePlaying = onTogglePlaying,
                onToggleLongTitle = onToggleLongTitle,
                onToggleArtwork = onToggleArtwork,
                onToggleLyrics = onToggleLyrics,
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp)) {
        // Below this width the four edit actions plus a worded Save no longer fit on one line.
        val compactSave = maxWidth < CompactSaveWidth
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LookActionGroup(
                canUndo = canUndo,
                canRedo = canRedo,
                edited = edited,
                canCompare = canCompare,
                comparing = comparing,
                undoLabels = undoLabels,
                onUndo = onUndo,
                onUndoSteps = onUndoSteps,
                onRedo = onRedo,
                onRevert = onRevert,
                onCompare = onCompare,
            )
            Spacer(Modifier.weight(1f))
            SaveSplitButton(onSave = onSave, onSaveAsNew = onSaveAsNew, onOpenLooks = onOpenGallery, compact = compactSave)
        }
        }
    }
}

private val CompactSaveWidth = 312.dp
private val ButtonTarget = 48.dp
private val UndoRow = 36.dp
private val UndoHeader = 32.dp
private val UndoMenuPadding = 16.dp

/** The four edit actions as one connected group: 2dp seams, 48dp targets and tonal fills. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
private fun LookActionGroup(
    canUndo: Boolean,
    canRedo: Boolean,
    edited: Boolean,
    canCompare: Boolean,
    comparing: Boolean,
    undoLabels: List<String>,
    onUndo: () -> Unit,
    onUndoSteps: (Int) -> Unit,
    onRedo: () -> Unit,
    onRevert: () -> Unit,
    onCompare: (Boolean) -> Unit,
) {
    var historyOpen by remember { mutableStateOf(false) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            GroupActionButton(
                icon = Icons.AutoMirrored.Filled.Undo,
                description = if (undoLabels.size > 1) {
                    stringResource(R.string.settings_undo_last_change_hold_for_the_undo)
                } else {
                    stringResource(R.string.settings_undo_last_change)
                },
                enabled = canUndo,
                shape = connectedButtonShapes(0, 3).shape,
                pressedShape = connectedButtonShapes(0, 3).pressedShape,
                onClick = onUndo,
                onLongClick = if (undoLabels.size > 1) {
                    { historyOpen = true }
                } else {
                    null
                },
            )
            InamiDropdownMenu(
                expanded = historyOpen,
                onDismissRequest = { historyOpen = false },
                offset = DpOffset(
                    0.dp,
                    -(ButtonTarget + UndoMenuPadding + UndoHeader + UndoRow * undoLabels.size),
                ),
            ) {
                Text(
                    stringResource(R.string.settings_undo_history),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
                )
                undoLabels.forEachIndexed { index, label ->
                    DropdownMenuItem(
                        modifier = Modifier.height(UndoRow),
                        text = {
                            Text(
                                label,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingIcon = if (index == 0) {
                            {
                                Text(
                                    stringResource(R.string.settings_next),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            historyOpen = false
                            onUndoSteps(index + 1)
                        },
                    )
                }
            }
        }
        GroupActionButton(
            icon = Icons.AutoMirrored.Filled.Redo,
            description = stringResource(R.string.settings_redo_the_change),
            enabled = canRedo,
            shape = connectedButtonShapes(1, 3).shape,
            pressedShape = connectedButtonShapes(1, 3).pressedShape,
            onClick = onRedo,
        )
        GroupActionButton(
            icon = Icons.Rounded.SettingsBackupRestore,
            description = stringResource(R.string.settings_go_back_to_the_applied_look),
            enabled = edited,
            shape = connectedButtonShapes(2, 3).shape,
            pressedShape = connectedButtonShapes(2, 3).pressedShape,
            onClick = onRevert,
        )
        CompareActionButton(
            enabled = canCompare,
            pressed = comparing,
            onPressedChange = onCompare,
            shape = connectedButtonShapes(3, 3).shape,
            pressedShape = connectedButtonShapes(3, 3).pressedShape,
        )
    }
}

/** One segment of the header's group. Disabled segments lose their fill, so they never look active. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupActionButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    shape: Shape,
    pressedShape: Shape,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Surface(
        shape = if (pressed) pressedShape else shape,
        color = if (enabled) colors.secondaryContainer else colors.onSurface.copy(alpha = 0.10f),
        contentColor = if (enabled) colors.onSecondaryContainer else colors.onSurface.copy(alpha = 0.38f),
        modifier = Modifier
            .size(48.dp)
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                onLongClickLabel = onLongClick?.let { stringResource(R.string.settings_show_the_undo_history) },
                onLongClick = onLongClick,
                onClick = {
                    haptic.quickClick()
                    onClick()
                },
            )
            .semantics { contentDescription = description },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun CompareActionButton(
    enabled: Boolean,
    pressed: Boolean,
    onPressedChange: (Boolean) -> Unit,
    shape: Shape,
    pressedShape: Shape,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = if (pressed) pressedShape else shape,
        color = when {
            pressed -> colors.secondary
            enabled -> colors.secondaryContainer
            else -> colors.onSurface.copy(alpha = 0.10f)
        },
        contentColor = when {
            !enabled -> colors.onSurface.copy(alpha = 0.38f)
            pressed -> colors.onSecondary
            else -> colors.onSecondaryContainer
        },
        modifier = Modifier
            .size(48.dp)
            .then(
                if (enabled) {
                    Modifier.pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                haptic.quickClick()
                                onPressedChange(true)
                                tryAwaitRelease()
                                onPressedChange(false)
                            },
                        )
                    }
                } else {
                    Modifier
                },
            )
            .semantics {
                contentDescription = "Hold to see the look you started from"
                stateDescription = if (pressed) "Showing the original look" else "Showing the edited look"
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Compare, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SaveSplitButton(
    onSave: () -> Unit,
    onSaveAsNew: () -> Unit,
    onOpenLooks: () -> Unit,
    compact: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val turn by animateFloatAsState(
        targetValue = if (open) 180f else 0f,
        animationSpec = motion.fastSpatial(),
        label = "saveChevron",
    )
    Box {
        SplitButtonLayout(
            leadingButton = {
                SplitButtonDefaults.TonalLeadingButton(
                    onClick = {
                        haptic.quickClick()
                        onSave()
                    },
                    modifier = Modifier.height(48.dp),
                ) {
                    if (compact) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = stringResource(R.string.settings_save_look), modifier = Modifier.size(20.dp))
                    } else {
                        Text(stringResource(R.string.settings_save), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                    }
                }
            },
            trailingButton = {
                SplitButtonDefaults.TonalTrailingButton(
                    checked = open,
                    onCheckedChange = { open = it },
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(
                        Icons.Rounded.ExpandMore,
                        contentDescription = stringResource(R.string.settings_more_save_options),
                        modifier = Modifier.size(18.dp).rotate(turn),
                    )
                }
            },
        )
        InamiDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_save_as_new),
                onClick = {
                    open = false
                    onSaveAsNew()
                },
            )
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_open_your_looks),
                onClick = {
                    open = false
                    onOpenLooks()
                },
            )
        }
    }
}

@Composable
private fun PreviewStateButton(
    playing: Boolean,
    longTitle: Boolean,
    noArtwork: Boolean,
    lyrics: Boolean,
    onTogglePlaying: () -> Unit,
    onToggleLongTitle: () -> Unit,
    onToggleArtwork: () -> Unit,
    onToggleLyrics: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilledTonalButton(
            onClick = { open = true },
            contentPadding = PaddingValues(horizontal = 12.dp),
            modifier = Modifier
                .height(48.dp)
                .semantics { contentDescription = "Preview state: ${if (playing) "playing" else "paused"}" },
        ) {
            Icon(
                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.settings_preview), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
        }
        InamiDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                stringResource(R.string.settings_preview),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
            )
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_playing),
                selected = playing,
                onClick = { open = false; onTogglePlaying() },
            )
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_long_title),
                selected = longTitle,
                onClick = { open = false; onToggleLongTitle() },
            )
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_no_artwork),
                selected = noArtwork,
                onClick = { open = false; onToggleArtwork() },
            )
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_lyrics_open),
                selected = lyrics,
                onClick = { open = false; onToggleLyrics() },
            )
        }
    }
}

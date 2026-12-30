package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.connectedButtonShapes
import com.tanos.inami.designsystem.theme.partCorner
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.SavedPlayerLook
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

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

/**
 * One quiet row: the look's name opens the gallery, the edit actions sit beside it, and everything that is needed
 * less often waits in the menu.
 */
@Composable
internal fun LookHeader(
    active: ActiveLook,
    edited: Boolean,
    tapHint: Boolean,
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
    val motion = InamiMotion.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LookName(
            name = active.name(),
            status = when {
                comparing -> stringResource(R.string.settings_before_the_changes)
                edited -> stringResource(R.string.settings_edited)
                tapHint -> stringResource(R.string.settings_tap_a_part_to_edit)
                else -> stringResource(R.string.settings_applied)
            },
            highlighted = edited || comparing,
            onClick = onOpenGallery,
            modifier = Modifier.weight(1f),
        )
        UndoButton(enabled = canUndo, labels = undoLabels, onUndo = onUndo, onUndoSteps = onUndoSteps)
        AnimatedVisibility(
            visible = canCompare,
            enter = expandHorizontally(motion.fastSpatial()) + fadeIn(motion.effects()),
            exit = shrinkHorizontally(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
        ) {
            CompareButton(pressed = comparing, onPressedChange = onCompare)
        }
        SaveButton(edited = edited, onSave = onSave)
        MoreMenu(
            canRedo = canRedo,
            edited = edited,
            playing = playing,
            longTitle = longTitle,
            noArtwork = noArtwork,
            lyrics = lyrics,
            onRedo = onRedo,
            onRevert = onRevert,
            onSaveAsNew = onSaveAsNew,
            onTogglePlaying = onTogglePlaying,
            onToggleLongTitle = onToggleLongTitle,
            onToggleArtwork = onToggleArtwork,
            onToggleLyrics = onToggleLyrics,
            onSwitchToSimple = onSwitchToSimple,
        )
    }
}

@Composable
private fun LookName(
    name: String,
    status: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val statusColor by animateColorAsState(
        if (highlighted) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
        motion.effects(),
        label = "lookStatus",
    )
    Column(
        modifier
            .clip(cardShapes.medium)
            .clickable(onClickLabel = stringResource(R.string.settings_open_presets_and_saved_looks), role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(
                targetState = name,
                transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                label = "lookName",
                modifier = Modifier.weight(1f, fill = false),
            ) { shown ->
                Text(
                    shown,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp).size(20.dp),
            )
        }
        Text(
            status,
            style = MaterialTheme.typography.labelMedium,
            color = statusColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val ButtonTarget = 48.dp
private val ButtonSize = 40.dp
private val ButtonPressedCorner = 8.dp
private val UndoRow = 36.dp
private val UndoHeader = 32.dp
private val UndoMenuPadding = 16.dp

@Composable
private fun UndoButton(
    enabled: Boolean,
    labels: List<String>,
    onUndo: () -> Unit,
    onUndoSteps: (Int) -> Unit,
) {
    var historyOpen by remember { mutableStateOf(false) }
    val hasHistory = labels.size > 1
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box {
        HeaderButton(
            icon = Icons.AutoMirrored.Filled.Undo,
            pressed = pressed,
            enabled = enabled,
            modifier = Modifier
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onLongClickLabel = if (hasHistory) stringResource(R.string.settings_show_the_undo_history) else null,
                    onLongClick = if (hasHistory) {
                        { historyOpen = true }
                    } else {
                        null
                    },
                    onClick = onUndo,
                ),
            description = if (hasHistory) {
                stringResource(R.string.settings_undo_last_change_hold_for_the_undo)
            } else {
                stringResource(R.string.settings_undo_last_change)
            },
        )
        InamiDropdownMenu(
            expanded = historyOpen,
            onDismissRequest = { historyOpen = false },
            offset = DpOffset(0.dp, -(ButtonTarget + UndoMenuPadding + UndoHeader + UndoRow * labels.size)),
        ) {
            MenuLabel(stringResource(R.string.settings_undo_history))
            labels.forEachIndexed { index, label ->
                InamiDropdownMenuItem(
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
}

@Composable
private fun CompareButton(pressed: Boolean, onPressedChange: (Boolean) -> Unit) {
    val haptic = LocalHapticController.current
    val onChange by rememberUpdatedState(onPressedChange)
    // The button leaves when the last change is undone; a hold must not outlive it.
    DisposableEffect(Unit) { onDispose { onChange(false) } }
    HeaderButton(
        icon = Icons.Rounded.Compare,
        pressed = pressed,
        enabled = true,
        filledWhenPressed = true,
        description = stringResource(R.string.settings_hold_to_see_the_look_you_started_from),
        modifier = Modifier
            .pointerInput(haptic) {
                detectTapGestures(
                    onPress = {
                        haptic.quickClick()
                        onChange(true)
                        tryAwaitRelease()
                        onChange(false)
                    },
                )
            }
            .semantics {
                stateDescription = if (pressed) "Showing the original look" else "Showing the edited look"
            },
    )
}

/** A tonal icon button whose own gestures come in through [modifier]; it squares off while pressed. */
@Composable
private fun HeaderButton(
    icon: ImageVector,
    description: String,
    pressed: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    filledWhenPressed: Boolean = false,
) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val resting = partCorner(CornerPart.BUTTON).coerceAtMost(ButtonSize / 2)
    val corner by animateDpAsState(
        if (pressed) resting.coerceAtMost(ButtonPressedCorner) else resting,
        motion.fastSpatial(),
        label = "headerButtonCorner",
    )
    val container by animateColorAsState(
        when {
            !enabled -> colors.onSurface.copy(alpha = 0.1f)
            pressed && filledWhenPressed -> colors.secondary
            else -> colors.secondaryContainer
        },
        motion.effects(),
        label = "headerButtonContainer",
    )
    val content by animateColorAsState(
        when {
            !enabled -> colors.onSurface.copy(alpha = 0.38f)
            pressed && filledWhenPressed -> colors.onSecondary
            else -> colors.onSecondaryContainer
        },
        motion.effects(),
        label = "headerButtonContent",
    )
    Box(
        modifier = Modifier
            .size(ButtonTarget)
            .then(modifier)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(ButtonSize)
                .graphicsLayer {
                    shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
                    clip = true
                }
                .drawBehind { drawRect(container) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        }
    }
}

/** Fills with the primary colour once there is something to save. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SaveButton(edited: Boolean, onSave: () -> Unit) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (edited) colors.primary else colors.secondaryContainer,
        motion.effects(),
        label = "saveContainer",
    )
    val content by animateColorAsState(
        if (edited) colors.onPrimary else colors.onSecondaryContainer,
        motion.effects(),
        label = "saveContent",
    )
    val label = stringResource(R.string.settings_save_look)
    val shapes = buttonShapesFor(ButtonSize)
    InamiTooltip(label) {
        FilledIconButton(
            onClick = onSave,
            shapes = IconButtonDefaults.shapes(shape = shapes.shape, pressedShape = shapes.pressedShape),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = container, contentColor = content),
        ) {
            Icon(Icons.Rounded.BookmarkAdd, contentDescription = label, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun MoreMenu(
    canRedo: Boolean,
    edited: Boolean,
    playing: Boolean,
    longTitle: Boolean,
    noArtwork: Boolean,
    lyrics: Boolean,
    onRedo: () -> Unit,
    onRevert: () -> Unit,
    onSaveAsNew: () -> Unit,
    onTogglePlaying: () -> Unit,
    onToggleLongTitle: () -> Unit,
    onToggleArtwork: () -> Unit,
    onToggleLyrics: () -> Unit,
    onSwitchToSimple: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val haptic = LocalHapticController.current
    fun pick(action: () -> Unit): () -> Unit = {
        open = false
        action()
    }
    Box {
        val label = stringResource(R.string.settings_more_options)
        InamiTooltip(label) {
            IconButton(
                onClick = {
                    haptic.quickClick()
                    open = true
                },
            ) {
                Icon(Icons.Rounded.MoreVert, contentDescription = label)
            }
        }
        InamiDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_redo_the_change),
                enabled = canRedo,
                leadingIcon = { MenuIcon(Icons.AutoMirrored.Filled.Redo) },
                onClick = pick(onRedo),
            )
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_go_back_to_the_applied_look),
                enabled = edited,
                leadingIcon = { MenuIcon(Icons.Rounded.SettingsBackupRestore) },
                onClick = pick(onRevert),
            )
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_save_as_new),
                leadingIcon = { MenuIcon(Icons.Rounded.BookmarkAdd) },
                onClick = pick(onSaveAsNew),
            )
            MenuDivider()
            MenuLabel(stringResource(R.string.settings_preview))
            InamiDropdownMenuItem(stringResource(R.string.settings_playing), pick(onTogglePlaying), selected = playing)
            InamiDropdownMenuItem(stringResource(R.string.settings_long_title), pick(onToggleLongTitle), selected = longTitle)
            InamiDropdownMenuItem(stringResource(R.string.settings_no_artwork), pick(onToggleArtwork), selected = noArtwork)
            InamiDropdownMenuItem(stringResource(R.string.settings_lyrics_open), pick(onToggleLyrics), selected = lyrics)
            MenuDivider()
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_simple_editor),
                leadingIcon = { MenuIcon(Icons.Rounded.AutoAwesome) },
                onClick = pick(onSwitchToSimple),
            )
        }
    }
}

@Composable
private fun MenuIcon(icon: ImageVector) = Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))

@Composable
private fun MenuDivider() = HorizontalDivider(
    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    color = MaterialTheme.colorScheme.outlineVariant,
)

@Composable
private fun MenuLabel(text: String) = Text(
    text,
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
)

/**
 * A connected button group switches the open section, like the topics of the Simple editor. The open one changes shape,
 * fills and shows its icon, and the row brings it to the middle, also when it was picked in the preview.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LookSectionTabs(
    sections: List<PlayerLookSection>,
    selected: PlayerLookSection,
    onSelect: (PlayerLookSection) -> Unit,
) {
    val motion = InamiMotion.current
    val scroll = rememberScrollState()
    val centers = remember(sections) { IntArray(sections.size) }
    LaunchedEffect(sections, selected) {
        val index = sections.indexOf(selected)
        if (index < 0) return@LaunchedEffect
        val viewport = snapshotFlow { scroll.viewportSize }.first { it > 0 }
        scroll.animateScrollTo((centers[index] - viewport / 2).coerceIn(0, scroll.maxValue), motion.spatial())
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scroll)
            .padding(horizontal = 16.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        sections.forEachIndexed { index, section ->
            val checked = section == selected
            ToggleButton(
                checked = checked,
                onCheckedChange = { if (!checked) onSelect(section) },
                shapes = connectedButtonShapes(index, sections.lastIndex),
                colors = ToggleButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier
                    .heightIn(min = ButtonTarget)
                    .onPlaced { centers[index] = (it.positionInParent().x + it.size.width / 2f).roundToInt() }
                    .semantics {
                        role = Role.Tab
                        this.selected = checked
                    },
            ) {
                AnimatedVisibility(
                    visible = checked,
                    enter = expandHorizontally(motion.fastSpatial()) + fadeIn(motion.fastEffects()),
                    exit = shrinkHorizontally(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
                ) {
                    Icon(section.icon, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
                }
                Text(
                    section.title,
                    style = if (checked) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

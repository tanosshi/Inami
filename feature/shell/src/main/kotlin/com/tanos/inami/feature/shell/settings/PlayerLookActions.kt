package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.tanos.inami.data.toggle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerBackdrop
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders

@Composable
internal fun ActionsSection(editor: LookEditor) {
    ActionsBoard(editor)
    LookNote(stringResource(R.string.settings_ambience_lives_in_its_own_settings_page))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionsBoard(editor: LookEditor) {
    val look = editor.look
    val haptic = LocalHapticController.current
    // Read only from drag handlers, so plain maps: writing them during layout must not invalidate composition.
    val slotBounds = remember { mutableMapOf<PlayerActionPosition, Rect>() }
    val chipBounds = remember { mutableMapOf<PlayerCustomAction, Rect>() }
    var dragged by remember { mutableStateOf<PlayerCustomAction?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var hovered by remember { mutableStateOf<PlayerActionPosition?>(null) }
    var menuFor by remember { mutableStateOf<PlayerCustomAction?>(null) }

    val hasComments = LocalProviders.current.supports(ProviderCapability.COMMENTS)

    fun slotActions(slot: PlayerActionPosition): List<PlayerCustomAction> = look.playerActionOrder.filter { action ->
        action != PlayerCustomAction.AMBIENCE && (hasComments || action != PlayerCustomAction.COMMENTS) &&
            look.effectivePositionOf(action).boardSlot() == slot
    }

    fun endDrag() {
        dragged = null
        dragOffset = Offset.Zero
        hovered = null
    }

    fun drop() {
        val action = dragged
        val point = action?.let { chipBounds[it]?.center }?.plus(dragOffset)
        val target = point?.let { p -> slotBounds.entries.firstOrNull { it.value.contains(p) }?.key }
        if (action != null && target != null && look.effectivePositionOf(action).boardSlot() != target) {
            editor.commit { it.withPosition(action, target, preferFreeSide = true) }
            haptic.quickClick()
        }
        endDrag()
    }

    val offTray = slotActions(PlayerActionPosition.HIDDEN)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BoardSlots.forEach { slot ->
            LookGroupLabel(
                when (slot) {
                    PlayerActionPosition.TOP_BAR -> stringResource(R.string.settings_top_bar)
                    PlayerActionPosition.TRACK_INFO -> stringResource(R.string.settings_beside_the_title)
                    PlayerActionPosition.TRANSPORT_START -> stringResource(R.string.settings_beside_play)
                    else -> stringResource(R.string.settings_bottom_row)
                },
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { slotBounds[slot] = it.boundsInRoot() },
                shape = cardShape(20.dp),
                color = if (hovered == slot) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            ) {
                val actions = slotActions(slot)
                if (actions.isEmpty()) {
                    Text(
                        stringResource(R.string.settings_drop_an_action_here),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                    )
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        actions.forEach { action ->
                            ActionChip(
                                action = action,
                                position = look.effectivePositionOf(action),
                                dragging = dragged == action,
                                offset = if (dragged == action) dragOffset else Offset.Zero,
                                onBounds = { if (dragged != action) chipBounds[action] = it },
                                onDragStart = {
                                    dragged = action
                                    dragOffset = Offset.Zero
                                    haptic.sectionOpen()
                                },
                                onDrag = { delta ->
                                    dragOffset += delta
                                    val bounds = chipBounds[action]
                                    if (bounds != null) {
                                        val point = bounds.center.plus(dragOffset)
                                        val slotUnder = slotBounds.entries.firstOrNull { it.value.contains(point) }?.key
                                        if (slotUnder != hovered) {
                                            hovered = slotUnder
                                            if (slotUnder != null) haptic.dockIconMagnetism(0.6f)
                                        }
                                    }
                                },
                                onDragEnd = ::drop,
                                onDragCancel = ::endDrag,
                                onClick = { menuFor = action },
                            )
                        }
                    }
                }
            }
        }
        LookGroupLabel(stringResource(R.string.settings_off))
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { slotBounds[PlayerActionPosition.HIDDEN] = it.boundsInRoot() },
            shape = cardShape(20.dp),
            color = if (hovered == PlayerActionPosition.HIDDEN) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        ) {
            if (offTray.isEmpty()) {
                Text(
                    stringResource(R.string.settings_every_action_is_on_the_player),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                )
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    offTray.forEach { action ->
                        ActionChip(
                            action = action,
                            position = PlayerActionPosition.HIDDEN,
                            dragging = dragged == action,
                            offset = if (dragged == action) dragOffset else Offset.Zero,
                            onBounds = { if (dragged != action) chipBounds[action] = it },
                            onDragStart = {
                                dragged = action
                                dragOffset = Offset.Zero
                            },
                            onDrag = { delta ->
                                dragOffset += delta
                                val bounds = chipBounds[action]
                                if (bounds != null) {
                                    val point = bounds.center.plus(dragOffset)
                                    val slotUnder = slotBounds.entries.firstOrNull { it.value.contains(point) }?.key
                                    if (slotUnder != hovered) {
                                        hovered = slotUnder
                                        if (slotUnder != null) haptic.dockIconMagnetism(0.6f)
                                    }
                                }
                            },
                            onDragEnd = ::drop,
                            onDragCancel = ::endDrag,
                            onClick = { menuFor = action },
                        )
                    }
                }
            }
        }
        Text(
            stringResource(R.string.settings_drag_a_chip_to_another_row_or),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }

    val health = LocalFeatureHealth.current
    menuFor?.let { action ->
        ActionPlacementMenu(
            action = action,
            look = look,
            expanded = true,
            onDismiss = { menuFor = null },
            onPosition = { position ->
                menuFor = null
                health.toggle(action.feature, position != PlayerActionPosition.HIDDEN) {
                    editor.commit { it.withPosition(action, position) }
                }
            },
            onMove = { direction ->
                menuFor = null
                editor.commit { it.withActionMoved(action, direction) }
            },
            onEnabled = { on ->
                menuFor = null
                health.toggle(action.feature, on) { editor.commit { it.withActionEnabled(action, on) } }
            },
        )
    }
}

@Composable
private fun ActionChip(
    action: PlayerCustomAction,
    position: PlayerActionPosition,
    dragging: Boolean,
    offset: Offset,
    onBounds: (Rect) -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onClick: () -> Unit,
) {
    val shape = partShape(CornerPart.BUTTON)
    Box(
        modifier = Modifier
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer {
                translationX = offset.x
                translationY = offset.y
                scaleX = if (dragging) 1.06f else 1f
                scaleY = if (dragging) 1.06f else 1f
            }
            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .pointerInput(action) {
                detectDragGestures(
                    onDragStart = { onDragStart() },
                    onDrag = { change, delta ->
                        change.consume()
                        onDrag(delta)
                    },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragCancel() },
                )
            }
            .clip(shape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .clickable(onClickLabel = stringResource(R.string.settings_change_its_place), role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "${action.label()}, ${position.label()}. Double tap to change its place" }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(action.icon(), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(action.label(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val PlayerCustomAction.feature: FeatureId?
    get() = FeatureId.COMMENTS.takeIf { this == PlayerCustomAction.COMMENTS }

@Composable
private fun ActionPlacementMenu(
    action: PlayerCustomAction,
    look: PlayerLookSnapshot,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onPosition: (PlayerActionPosition) -> Unit,
    onMove: (Int) -> Unit,
    onEnabled: (Boolean) -> Unit,
) {
    val haptic = LocalHapticController.current
    val position = look.effectivePositionOf(action)
    val siblings = look.actionsAt(position)
    val index = look.playerActionOrder.indexOf(action)
    val canReorder = position.supportsOrdering() && siblings.size > 1
    val on = look.isActionOn(action)
    InamiDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        InamiDropdownMenuItem(
            text = if (on) stringResource(R.string.settings_hide_it) else stringResource(R.string.settings_show_it),
            leadingIcon = {
                Icon(if (on) Icons.Filled.VisibilityOff else Icons.Filled.Check, contentDescription = null)
            },
            onClick = { haptic.quickClick(); onEnabled(!on) },
        )
        if (canReorder) {
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_move_earlier),
                leadingIcon = { Icon(Icons.Filled.ArrowUpward, null) },
                enabled = siblings.indexOf(action) > 0,
                onClick = { haptic.quickClick(); onMove(-1) },
            )
            InamiDropdownMenuItem(
                text = stringResource(R.string.settings_move_later),
                leadingIcon = { Icon(Icons.Filled.ArrowDownward, null) },
                enabled = siblings.indexOf(action) in 0 until siblings.lastIndex,
                onClick = { haptic.quickClick(); onMove(1) },
            )
        }
        PlayerActionPosition.entries.forEach { option ->
            InamiDropdownMenuItem(
                text = option.label(),
                leadingIcon = {
                    when {
                        option == position -> Icon(Icons.Filled.Check, null)
                        option == PlayerActionPosition.HIDDEN -> Icon(Icons.Filled.VisibilityOff, null)
                        else -> Spacer(Modifier.size(24.dp))
                    }
                },
                onClick = {
                    if (option != position) {
                        haptic.quickClick()
                        onPosition(option)
                    }
                },
            )
        }
    }
}

internal fun PlayerBackdrop.label(): String = when (this) {
    PlayerBackdrop.THEME -> "Theme"
    PlayerBackdrop.MESH -> "Mesh"
    PlayerBackdrop.BLUR -> "Blur"
    PlayerBackdrop.FLUID -> "Fluid"
}

internal fun PlayerBackdrop.hint(): String = when (this) {
    PlayerBackdrop.THEME -> "Material You surface"
    PlayerBackdrop.MESH -> "The cover's own colours, continuing below it"
    PlayerBackdrop.BLUR -> "The cover, blurred across the whole page"
    PlayerBackdrop.FLUID -> "Copies of the cover flowing under a deep blur"
}

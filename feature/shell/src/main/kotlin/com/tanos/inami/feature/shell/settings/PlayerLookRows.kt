package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.rememberSliderDetentHaptics
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerLookSnapshot
import kotlin.math.abs
import kotlin.math.roundToInt

/** Outer corner of a group, from M3's ten-step scale. */
private val GroupOuterCorner = 28.dp

/** Inner corner: a small radius, so the ends of a run keep the large corner and the middle stays tight. */
private val GroupInnerCorner = 8.dp
private val GroupGap = 2.dp

/** Where the group a row belongs to sits in the window, so the first and last rows can take the large corner. */
private val LocalLookGroupBounds = androidx.compose.runtime.staticCompositionLocalOf { Rect.Zero }

/** Room under the sheet's content for the navigation bar; the sheet gives the list its full height back. */
internal val LocalLookBottomInset = androidx.compose.runtime.compositionLocalOf { 0.dp }

/** Tells the screen a slider is under the finger, so the sheet can give the preview its room back. */
internal val LocalLookSliderDrag = androidx.compose.runtime.staticCompositionLocalOf<(Boolean) -> Unit> { {} }

/** What the editor writes: one change callback for the whole screen instead of one per switch. */
internal class LookEditor(
    val look: PlayerLookSnapshot,
    val onEdit: ((PlayerLookSnapshot) -> PlayerLookSnapshot) -> Unit,
    private val onDraft: (PlayerLookSnapshot?) -> Unit,
) {
    /** A value that changes nothing on screen yet, for a slider that is still under the finger. */
    fun draft(transform: (PlayerLookSnapshot) -> PlayerLookSnapshot) = onDraft(transform(look))

    fun commit(transform: (PlayerLookSnapshot) -> PlayerLookSnapshot) {
        onDraft(null)
        onEdit(transform)
    }

}

/** A one-tap way out of a disabled control, used instead of a note that sends you to another section. */
internal data class LookFix(val label: String, val onClick: () -> Unit)

/** Connected list group: the outer clip rounds the ends, items keep small inner corners between gaps. */
@Composable
internal fun LookGroup(content: @Composable ColumnScope.() -> Unit) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { bounds = it.boundsInWindow() }
            .clip(RoundedCornerShape(GroupOuterCorner)),
        verticalArrangement = Arrangement.spacedBy(GroupGap),
    ) {
        CompositionLocalProvider(LocalLookGroupBounds provides bounds) { content() }
    }
}

/**
 * One row of a group. The first and the last row take the group's large corner, so a run reads as one block;
 * a row on its own keeps the large corner on every side. [interaction] is applied above the fill so its
 * ripple stays visible.
 */
@Composable
internal fun LookItem(
    modifier: Modifier = Modifier,
    interaction: Modifier = Modifier,
    verticalPadding: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val group = LocalLookGroupBounds.current
    var self by remember { mutableStateOf(Rect.Zero) }
    val alone = group.height <= 0f || self.height <= 0f
    val first = alone || self.top <= group.top + 0.5f
    val last = alone || self.bottom >= group.bottom - 0.5f
    val shape = RoundedCornerShape(
        topStart = if (first) GroupOuterCorner else GroupInnerCorner,
        topEnd = if (first) GroupOuterCorner else GroupInnerCorner,
        bottomStart = if (last) GroupOuterCorner else GroupInnerCorner,
        bottomEnd = if (last) GroupOuterCorner else GroupInnerCorner,
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { self = it.boundsInWindow() }
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(interaction)
            .padding(horizontal = 16.dp, vertical = verticalPadding),
        content = content,
    )
}

@Composable
private fun RowTitle(title: String, modified: Boolean, onReset: (() -> Unit)?, enabled: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (modified && onReset != null) {
            IconButton(onClick = onReset, modifier = Modifier.size(32.dp).offset(x = 7.dp)) {
                Icon(
                    Icons.Rounded.RestartAlt,
                    contentDescription = "Restore $title to its default",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** A percentage slider whose readout is its value; the lyrics screen's name for [LookSlider]. */
@Composable
internal fun LookPercentSlider(
    title: String,
    value: Int,
    range: IntRange,
    onDraft: (Int) -> Unit,
    onCommit: (Int) -> Unit,
    steps: Int = 0,
) {
    LookSlider(
        title = title,
        value = value,
        range = range,
        valueLabel = { "$it%" },
        onPreview = onDraft,
        onCommit = onCommit,
        steps = steps,
    )
}

@Composable
internal fun LookSwitch(
    title: String,
    supporting: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    disabledReason: String? = null,
    disabledFix: LookFix? = null,
    modified: Boolean = false,
    onReset: (() -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    LookItem(
        modifier = modifier,
        interaction = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch) {
            haptic.toggleSwitch()
            onCheckedChange(it)
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val note = disabledReason ?: supporting
                if (note != null) {
                    Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (disabledFix != null) {
                    FilledTonalButton(
                        onClick = disabledFix.onClick,
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        Text(disabledFix.label)
                    }
                }
            }
            if (modified && onReset != null) {
                IconButton(onClick = onReset, modifier = Modifier.size(32.dp).offset(x = 7.dp)) {
                    Icon(
                        Icons.Rounded.RestartAlt,
                        contentDescription = "Restore $title to its default",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            InamiSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}

@Composable
internal fun <T> LookChoice(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    disabledReason: String? = null,
    disabledFix: LookFix? = null,
    modified: Boolean = false,
    onReset: (() -> Unit)? = null,
) {
    LookItem(modifier, verticalPadding = 12.dp) {
        RowTitle(title, modified, onReset, enabled = disabledReason == null)
        if (supporting != null) {
            Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (disabledReason != null) {
            Text(
                disabledReason,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (disabledFix != null) {
                FilledTonalButton(onClick = disabledFix.onClick, modifier = Modifier.padding(top = 8.dp)) {
                    Text(disabledFix.label)
                }
            }
        }
        InamiConnectedChoiceGroup(
            options = options,
            selected = selected,
            onSelect = onSelect,
            label = label,
            modifier = Modifier.padding(top = 4.dp),
            disabledReason = { disabledReason },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
    }
}

@Composable
internal fun LookNote(
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    LookItem {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null && onAction != null) {
                FilledTonalButton(onClick = onAction) { Text(actionLabel) }
            }
        }
    }
}

@Composable
internal fun LookLink(
    title: String,
    value: String,
    buttonLabel: String,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticController.current
    LookItem(interaction = Modifier.clickable(onClick = { haptic.quickClick(); onClick() })) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalButton(onClick = onClick) {
                Text(buttonLabel)
                Spacer(Modifier.size(6.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/**
 * A whole-number slider with a default marker and a snap-back: stopping within two steps of the default lands
 * on it, so the "as shipped" value is always reachable without knowing the number.
 */
@Composable
internal fun LookSlider(
    title: String,
    value: Int,
    range: IntRange,
    valueLabel: (Int) -> String,
    onPreview: (Int) -> Unit,
    onCommit: (Int) -> Unit,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    defaultValue: Int? = null,
) {
    // The draft outlives the drag until the stored value catches up, so the thumb never jumps back.
    var dragging by remember { mutableStateOf<Float?>(null) }
    var released by remember { mutableStateOf(false) }
    LaunchedEffect(value) {
        if (!released) dragging = null
        released = false
    }
    val shown = dragging?.roundToInt() ?: value
    val ticks = rememberSliderDetentHaptics(
        range.first.toFloat()..range.last.toFloat(),
        detents = if (steps > 0) steps + 1 else 20,
    )
    val onDrag = LocalLookSliderDrag.current
    LookItem(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                valueLabel(shown),
                style = MaterialTheme.typography.labelLarge.tabularFigures(),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = dragging ?: value.toFloat(),
            onValueChange = {
                if (dragging == null) onDrag(true)
                ticks(it)
                dragging = it
                onPreview(it.roundToInt())
            },
            onValueChangeFinished = {
                val raw = dragging?.roundToInt()
                if (raw != null) {
                    val snapped = if (defaultValue != null && abs(raw - defaultValue) <= 2) defaultValue else raw
                    released = true
                    onCommit(snapped)
                }
                onDrag(false)
            },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = steps,
            modifier = Modifier.semantics { contentDescription = title },
        )
        if (defaultValue != null && defaultValue != shown) {
            Text(
                "Default ${valueLabel(defaultValue)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
internal fun ColumnScope.LookReveal(visible: Boolean, content: @Composable () -> Unit) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
        exit = shrinkVertically(motion.spatial()) + fadeOut(motion.fastEffects()),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(GroupGap)) { content() }
    }
}

/** A group heading above a run of items, e.g. the actions already sitting in this part of the player. */
@Composable
internal fun LookGroupLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

@Composable
internal fun LookPlacedActions(
    title: String,
    actions: List<PlayerCustomAction>,
    onOpenActions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LookItem(modifier, interaction = Modifier.clickable(onClick = onOpenActions)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    if (actions.isEmpty()) {
                        "Nothing sits here yet"
                    } else {
                        actions.joinToString(", ") { it.label() }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Open Actions",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Empty-state padding used by lists inside the sheet. */
internal val LookItemPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)

@Composable
internal fun LookDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

package com.tanos.inami.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.cardShape

/** One entry in a list where several can be picked. The whole row is the tap target. */
@Composable
fun InamiCheckRow(
    index: Int,
    count: Int,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    leading: @Composable (RowScope.() -> Unit)? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        index = index,
        count = count,
        modifier = modifier.semantics {
            role = Role.Checkbox
            toggleableState = ToggleableState(checked)
        },
        onClick = {
            haptic.quickClick()
            onCheckedChange(!checked)
        },
        enabled = enabled,
        containerColor = if (checked) colors.secondaryContainer else containerColor,
    ) {
        leading?.invoke(this)
        InamiRowText(
            title = title,
            detail = detail,
            color = if (checked) colors.onSecondaryContainer else colors.onSurface,
            detailColor = if (checked) colors.onSecondaryContainer else colors.onSurfaceVariant,
        )
        trailing?.invoke(this)
        Box(Modifier.clearAndSetSemantics {}) { Checkbox(checked = checked, onCheckedChange = null, enabled = enabled) }
    }
}

/** One thing that is on or off. The whole row is the tap target. */
@Composable
fun InamiSwitchRow(
    index: Int,
    count: Int,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    val haptic = LocalHapticController.current
    SegmentedListItem(
        index = index,
        count = count,
        modifier = modifier.semantics {
            role = Role.Switch
            toggleableState = ToggleableState(checked)
        },
        onClick = {
            haptic.quickClick()
            onCheckedChange(!checked)
        },
        enabled = enabled,
        containerColor = containerColor,
    ) {
        if (icon != null) InamiRowIcon(icon)
        InamiRowText(title, detail)
        Box(Modifier.clearAndSetSemantics {}) { InamiSwitch(checked = checked, onCheckedChange = null, enabled = enabled) }
    }
}

/** One thing to do. [tint] colours the icon and title, for an action that takes something away. */
@Composable
fun InamiActionRow(
    index: Int,
    count: Int,
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    SegmentedListItem(
        index = index,
        count = count,
        modifier = modifier,
        onClick = {
            haptic.quickClick()
            onClick()
        },
        enabled = enabled,
        containerColor = containerColor,
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        InamiRowText(title, detail, color = tint)
        trailing?.invoke(this)
    }
}

/** A row that opens more below itself. The caller shows the content in the row after it. */
@Composable
fun InamiFoldRow(
    index: Int,
    count: Int,
    title: String,
    open: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    val haptic = LocalHapticController.current
    val turn by animateFloatAsState(if (open) 180f else 0f, InamiMotion.current.fastSpatial(), label = "foldArrow")
    SegmentedListItem(
        index = index,
        count = count,
        modifier = modifier.semantics { stateDescription = if (open) "Open" else "Closed" },
        onClick = {
            if (open) haptic.sectionClose() else haptic.sectionOpen()
            onToggle()
        },
        containerColor = containerColor,
    ) {
        if (icon != null) Icon(icon, contentDescription = null)
        InamiRowText(title, detail)
        Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.graphicsLayer { rotationZ = turn })
    }
}

/** One short fact at the end of a row, like "Ready now". */
@Composable
fun InamiFactTag(text: String, modifier: Modifier = Modifier, highlighted: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = cardShape(8.dp),
        color = if (highlighted) colors.primaryContainer else colors.surfaceContainerHighest,
        contentColor = if (highlighted) colors.onPrimaryContainer else colors.onSurfaceVariant,
    ) {
        Text(
            text,
            style = if (highlighted) MaterialTheme.typography.labelMediumEmphasized else MaterialTheme.typography.labelMedium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

package com.tanos.inami.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.model.CornerPart

@Composable
fun InamiDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
        shape = InamiMenuDefaults.shape,
        containerColor = InamiMenuDefaults.containerColor,
        tonalElevation = 0.dp,
        shadowElevation = MenuShadowElevation,
        content = content,
    )
}

@Composable
fun InamiDropdownMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    destructive: Boolean = false,
) = InamiDropdownMenuItem({ Text(text) }, onClick, modifier, selected, enabled, leadingIcon, trailingIcon, destructive)

@Composable
fun InamiDropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    destructive: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val content = when {
        destructive -> colors.error
        selected -> colors.onTertiaryContainer
        else -> colors.onSurface
    }
    val icon = when {
        destructive -> colors.error
        selected -> colors.onTertiaryContainer
        else -> colors.onSurfaceVariant
    }
    DropdownMenuItem(
        text = text,
        onClick = onClick,
        modifier = modifier
            .padding(horizontal = ItemInset)
            .clip(partShape(CornerPart.MENU, 20.dp))
            .background(if (selected) colors.tertiaryContainer else Color.Transparent)
            .semantics { this.selected = selected },
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon ?: if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = null) }
        } else {
            null
        },
        colors = MenuDefaults.itemColors(
            textColor = content,
            leadingIconColor = icon,
            trailingIconColor = icon,
        ),
    )
}

/** The look of [InamiDropdownMenu], for menus that need their own anchor. */
object InamiMenuDefaults {
    val shape: Shape
        @Composable get() = partShape(CornerPart.MENU)

    val containerColor: Color
        @Composable get() {
            val colors = MaterialTheme.colorScheme
            return if (colors.surface.luminance() < 0.2f) {
                lerp(colors.surfaceContainerHigh, Color.White, 0.09f)
            } else {
                colors.surfaceContainer
            }
        }
}

private val MenuShadowElevation = 3.dp
private val ItemInset = 4.dp

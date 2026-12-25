package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.BottomBarStyle
import com.tanos.inami.model.NavMode
import com.tanos.inami.model.NavRailSide

private val PreviewIdleIcons: List<ImageVector> = listOf(
    Icons.Outlined.MusicNote,
    Icons.Outlined.Album,
    Icons.AutoMirrored.Outlined.QueueMusic,
)
private val PreviewIconSize = 14.dp

/** Grid order: the docked bar leads, the floating pill follows it. */
private val BottomBarStyleGrid: List<BottomBarStyle> = listOf(
    BottomBarStyle.STANDARD,
    BottomBarStyle.FLOATING,
    BottomBarStyle.TEXT,
    BottomBarStyle.SPOTLIGHT,
)

@Composable
internal fun NavigationLayoutCard(selected: NavMode, onSelect: (NavMode) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(title = stringResource(R.string.settings_navigation_layout), subtitle = stringResource(R.string.settings_where_the_library_tabs_live))
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(NavMode.TOP_AUXIO, NavMode.BOTTOM).forEach { mode ->
                NavChoiceTile(
                    label = if (mode == NavMode.BOTTOM) stringResource(R.string.shell_bottom_bar) else stringResource(R.string.shell_top_tabs),
                    selected = mode == selected,
                    onClick = { onSelect(mode) },
                    modifier = Modifier.weight(1f),
                ) { content -> LayoutPreview(bottom = mode == NavMode.BOTTOM, color = content) }
            }
        }
    }
}

/** Wide windows always use a rail, so the only real choice there is which edge it docks to. */
@Composable
internal fun NavRailSideCard(selected: NavRailSide, onSelect: (NavRailSide) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(title = stringResource(R.string.settings_navigation_layout), subtitle = stringResource(R.string.settings_which_side_the_tab_rail_sticks_to))
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NavRailSide.entries.forEach { side ->
                NavChoiceTile(
                    label = if (side == NavRailSide.LEFT) stringResource(R.string.settings_left) else stringResource(R.string.settings_right),
                    selected = side == selected,
                    onClick = { onSelect(side) },
                    modifier = Modifier.weight(1f),
                ) { content -> RailPreview(right = side == NavRailSide.RIGHT, color = content) }
            }
        }
    }
}

@Composable
internal fun BottomBarStyleCard(selected: BottomBarStyle, standardLabels: Boolean, onSelect: (BottomBarStyle) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(title = stringResource(R.string.settings_bottom_bar_style))
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BottomBarStyleGrid.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { style ->
                        NavChoiceTile(
                            label = style.label,
                            selected = style == selected,
                            onClick = { onSelect(style) },
                            modifier = Modifier.weight(1f),
                        ) { content -> BottomBarPreview(style = style, color = content, labels = standardLabels) }
                    }
                }
            }
        }
        Text(
            text = if (selected == BottomBarStyle.STANDARD && !standardLabels) stringResource(R.string.settings_classic_docked_bar_icons_only) else selected.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val BottomBarStyle.label: String
    get() = when (this) {
        BottomBarStyle.FLOATING -> "Floating"
        BottomBarStyle.STANDARD -> "Standard"
        BottomBarStyle.TEXT -> "Text only"
        BottomBarStyle.SPOTLIGHT -> "Spotlight"
    }

private val BottomBarStyle.description: String
    get() = when (this) {
        BottomBarStyle.FLOATING ->
            "Floating pill, liquid indicator"
        BottomBarStyle.STANDARD ->
            "Classic docked bar with labels"
        BottomBarStyle.TEXT ->
            "Tab names in a soft pill"
        BottomBarStyle.SPOTLIGHT ->
            "Selected tab expands with its name"
    }

@Composable
private fun NavChoiceTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    preview: @Composable (content: Color) -> Unit,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (selected) colors.secondaryContainer else colors.surfaceContainerHighest,
        motion.effects(),
        label = "navTileContainer",
    )
    val content by animateColorAsState(
        if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
        motion.effects(),
        label = "navTileContent",
    )
    val corner by animateDpAsState(if (selected) 12.dp else 20.dp, motion.fastSpatial(), label = "navTileCorner")
    val shape = cardShape(corner)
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
            .padding(vertical = 14.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
            preview(content)
        }
        Text(label, style = MaterialTheme.typography.labelLarge, color = content)
    }
}

@Composable
private fun LayoutPreview(bottom: Boolean, color: Color) {
    Column(
        modifier = Modifier
            .width(64.dp)
            .height(56.dp)
            .clip(cardShapes.medium)
            .background(color.copy(alpha = 0.08f))
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (!bottom) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(3) { index ->
                    Box(
                        Modifier.size(width = 12.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(color.copy(alpha = if (index == 0) 1f else 0.35f)),
                    )
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(if (bottom) 4 else 3) { index ->
                Box(
                    Modifier.height(4.dp)
                        .fillMaxWidth(if (index % 2 == 0) 0.9f else 0.65f)
                        .clip(CircleShape)
                        .background(color.copy(alpha = 0.35f)),
                )
            }
        }
        if (bottom) {
            Row(
                Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(color.copy(alpha = 0.16f)),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(3) { index ->
                    Box(
                        Modifier.size(width = if (index == 0) 12.dp else 5.dp, height = 5.dp)
                            .clip(CircleShape)
                            .background(color.copy(alpha = if (index == 0) 1f else 0.45f)),
                    )
                }
            }
        }
    }
}

@Composable
private fun RailPreview(right: Boolean, color: Color) {
    // Physical sides: the preview must match the label even in RTL.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = Modifier
                .width(64.dp)
                .height(56.dp)
                .clip(cardShapes.medium)
                .background(color.copy(alpha = 0.08f))
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val rail: @Composable () -> Unit = {
                Column(
                    Modifier.width(12.dp).fillMaxHeight().clip(CircleShape).background(color.copy(alpha = 0.16f))
                        .padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    repeat(3) { index ->
                        Box(
                            Modifier.size(width = 6.dp, height = if (index == 0) 8.dp else 5.dp)
                                .clip(CircleShape)
                                .background(color.copy(alpha = if (index == 0) 1f else 0.45f)),
                        )
                    }
                }
            }
            if (!right) rail()
            Column(Modifier.weight(1f).padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(4) { index ->
                    Box(
                        Modifier.height(4.dp)
                            .fillMaxWidth(if (index % 2 == 0) 0.9f else 0.65f)
                            .clip(CircleShape)
                            .background(color.copy(alpha = 0.35f)),
                    )
                }
            }
            if (right) rail()
        }
    }
}

@Composable
private fun BottomBarPreview(style: BottomBarStyle, color: Color, labels: Boolean) {
    when (style) {
        BottomBarStyle.FLOATING -> Row(
            modifier = Modifier
                .shadow(2.dp, CircleShape)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(width = 30.dp, height = 22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                PreviewIcon(Icons.Filled.Home, MaterialTheme.colorScheme.onPrimary)
            }
            PreviewIdleIcons.forEach { icon ->
                Box(Modifier.size(width = 24.dp, height = 22.dp), contentAlignment = Alignment.Center) {
                    PreviewIcon(icon, MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        BottomBarStyle.STANDARD -> DockedPreview(color) {
            PreviewSlot(selected = true) {
                Box(
                    Modifier.size(width = 26.dp, height = 16.dp).clip(CircleShape).background(color.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center,
                ) { PreviewIcon(Icons.Filled.Home, color) }
                if (labels) PreviewLabel(color, width = 18.dp, alpha = 1f)
            }
            PreviewIdleIcons.forEach { icon ->
                PreviewSlot(selected = false) {
                    Box(Modifier.height(16.dp), contentAlignment = Alignment.Center) { PreviewIcon(icon, color.copy(alpha = 0.6f)) }
                    if (labels) PreviewLabel(color, width = 16.dp, alpha = 0.45f)
                }
            }
        }
        BottomBarStyle.TEXT -> DockedPreview(color) {
            Box(
                Modifier.weight(1.3f).clip(CircleShape).background(color.copy(alpha = 0.2f)).padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) { PreviewLabel(color, width = 20.dp, alpha = 1f, height = 4.dp) }
            repeat(3) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    PreviewLabel(color, width = 16.dp, alpha = 0.45f, height = 4.dp)
                }
            }
        }
        BottomBarStyle.SPOTLIGHT -> DockedPreview(color) {
            Row(
                Modifier.weight(2.4f).height(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PreviewIcon(Icons.Filled.Home, MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(4.dp))
                PreviewLabel(MaterialTheme.colorScheme.onPrimary, width = 18.dp, alpha = 1f)
            }
            PreviewIdleIcons.forEach { icon ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { PreviewIcon(icon, color.copy(alpha = 0.6f)) }
            }
        }
    }
}

@Composable
private fun DockedPreview(color: Color, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(cardShapes.small)
            .background(color.copy(alpha = 0.1f))
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun RowScope.PreviewSlot(selected: Boolean, content: @Composable () -> Unit) {
    Column(
        Modifier.weight(if (selected) 1.2f else 1f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) { content() }
}

@Composable
private fun PreviewIcon(icon: ImageVector, tint: Color) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(PreviewIconSize))
}

@Composable
private fun PreviewLabel(color: Color, width: Dp, alpha: Float, height: Dp = 3.dp) {
    Box(Modifier.size(width = width, height = height).clip(CircleShape).background(color.copy(alpha = alpha)))
}

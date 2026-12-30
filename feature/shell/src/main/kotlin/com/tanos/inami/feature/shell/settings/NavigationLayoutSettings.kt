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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.BottomBarStyle
import com.tanos.inami.model.NavMode
import com.tanos.inami.model.NavRailSide
import com.tanos.inami.model.SideNavStyle
import com.tanos.inami.model.TabIndicatorStyle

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
    BottomBarStyle.BLOCKS,
    BottomBarStyle.DOCK,
)

private val NavModeOrder: List<NavMode> = listOf(NavMode.TOP_AUXIO, NavMode.BOTTOM, NavMode.SIDE, NavMode.MENU)

@Composable
internal fun NavigationLayoutCard(selected: NavMode, onSelect: (NavMode) -> Unit) {
    val labels = NavModeOrder.associateWith { mode ->
        stringResource(
            when (mode) {
                NavMode.TOP_AUXIO -> R.string.settings_nav_top
                NavMode.BOTTOM -> R.string.settings_nav_bottom
                NavMode.SIDE -> R.string.settings_nav_side
                NavMode.MENU -> R.string.settings_nav_menu
            },
        )
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(title = stringResource(R.string.settings_navigation_layout), subtitle = stringResource(R.string.settings_where_the_library_tabs_live))
        InamiConnectedChoiceGroup(
            options = NavModeOrder,
            selected = selected,
            onSelect = onSelect,
            label = labels::getValue,
            modifier = Modifier.fillMaxWidth(),
            maxPerLine = if (LocalDensity.current.fontScale > 1.3f) 2 else 4,
        )
    }
}

/** The styles of one place, two in a row, with a line about the chosen one. */
@Composable
private fun <T> NavStyleCard(
    title: String,
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    description: String,
    preview: @Composable (style: T, content: Color) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(title = title)
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { style ->
                        NavChoiceTile(
                            label = label(style),
                            selected = style == selected,
                            onClick = { onSelect(style) },
                            modifier = Modifier.weight(1f),
                        ) { content -> preview(style, content) }
                    }
                }
            }
        }
        NavStyleNote(description)
    }
}

@Composable
private fun NavStyleNote(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun TabIndicatorStyleCard(selected: TabIndicatorStyle, onSelect: (TabIndicatorStyle) -> Unit) {
    NavStyleCard(
        title = stringResource(R.string.settings_tab_indicator),
        options = TabIndicatorStyle.entries,
        selected = selected,
        onSelect = onSelect,
        label = { style ->
            stringResource(
                when (style) {
                    TabIndicatorStyle.UNDERLINE -> R.string.settings_underline
                    TabIndicatorStyle.PILL -> R.string.settings_filled
                    TabIndicatorStyle.CONNECTED -> R.string.settings_tab_connected
                    TabIndicatorStyle.HEADLINE -> R.string.settings_tab_headline
                },
            )
        },
        description = stringResource(
            when (selected) {
                TabIndicatorStyle.UNDERLINE -> R.string.settings_underline_note
                TabIndicatorStyle.PILL -> R.string.settings_filled_note
                TabIndicatorStyle.CONNECTED -> R.string.settings_tab_connected_note
                TabIndicatorStyle.HEADLINE -> R.string.settings_tab_headline_note
            },
        ),
    ) { style, content -> TabIndicatorSample(style = style, color = content) }
}

@Composable
internal fun SideNavStyleCard(
    selected: SideNavStyle,
    side: NavRailSide,
    onSelect: (SideNavStyle) -> Unit,
    onSideChange: (NavRailSide) -> Unit,
) {
    val left = stringResource(R.string.settings_left)
    val right = stringResource(R.string.settings_right)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NavStyleCard(
            title = stringResource(R.string.settings_side_bar_style),
            options = SideNavStyle.entries,
            selected = selected,
            onSelect = onSelect,
            label = { stringResource(if (it == SideNavStyle.TEXT) R.string.settings_side_text else R.string.settings_side_icons) },
            description = stringResource(
                if (selected == SideNavStyle.TEXT) R.string.settings_side_text_note else R.string.settings_side_icons_note,
            ),
        ) { style, content -> SidePreview(style, right = side == NavRailSide.RIGHT, color = content) }
        InamiConnectedChoiceGroup(
            options = NavRailSide.entries,
            selected = side,
            onSelect = onSideChange,
            label = { if (it == NavRailSide.LEFT) left else right },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** The menu has one look only, so there is nothing to pick and just the way it works to show. */
@Composable
internal fun NavMenuCard() {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        MenuPreview(MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.weight(1f)) { NavStyleNote(stringResource(R.string.settings_nav_menu_note)) }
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
    NavStyleCard(
        title = stringResource(R.string.settings_bottom_bar_style),
        options = BottomBarStyleGrid,
        selected = selected,
        onSelect = onSelect,
        label = { style ->
            stringResource(
                when (style) {
                    BottomBarStyle.FLOATING -> R.string.settings_bar_floating
                    BottomBarStyle.STANDARD -> R.string.settings_bar_standard
                    BottomBarStyle.TEXT -> R.string.settings_bar_text
                    BottomBarStyle.SPOTLIGHT -> R.string.settings_bar_spotlight
                    BottomBarStyle.BLOCKS -> R.string.settings_bar_blocks
                    BottomBarStyle.DOCK -> R.string.settings_bar_dock
                },
            )
        },
        description = stringResource(
            when (selected) {
                BottomBarStyle.FLOATING -> R.string.settings_bar_floating_note
                BottomBarStyle.STANDARD ->
                    if (standardLabels) R.string.settings_bar_standard_note else R.string.settings_classic_docked_bar_icons_only
                BottomBarStyle.TEXT -> R.string.settings_bar_text_note
                BottomBarStyle.SPOTLIGHT -> R.string.settings_bar_spotlight_note
                BottomBarStyle.BLOCKS -> R.string.settings_bar_blocks_note
                BottomBarStyle.DOCK -> R.string.settings_bar_dock_note
            },
        ),
    ) { style, content -> BottomBarPreview(style = style, color = content, labels = standardLabels) }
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

/** A small page next to its side bar. Left and right are physical, so the preview matches its label in RTL too. */
@Composable
private fun SidePreview(style: SideNavStyle, right: Boolean, color: Color) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = Modifier.width(72.dp).height(56.dp).clip(cardShapes.medium).background(color.copy(alpha = 0.08f)),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val bar: @Composable () -> Unit = {
                Column(
                    Modifier.width(18.dp).fillMaxHeight().background(color.copy(alpha = 0.16f)).padding(vertical = 8.dp),
                    horizontalAlignment = if (right) Alignment.End else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    repeat(3) { index ->
                        val open = index == 0
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            if (style == SideNavStyle.TEXT) {
                                if (open) {
                                    val block = if (right) cardShape(topStart = 6.dp, bottomStart = 6.dp) else cardShape(topEnd = 6.dp, bottomEnd = 6.dp)
                                    Box(
                                        Modifier.align(if (right) Alignment.CenterEnd else Alignment.CenterStart)
                                            .width(15.dp).fillMaxHeight().clip(block).background(MaterialTheme.colorScheme.primary),
                                    )
                                }
                                Box(
                                    Modifier.size(width = 3.dp, height = 9.dp).clip(CircleShape)
                                        .background(if (open) MaterialTheme.colorScheme.onPrimary else color.copy(alpha = 0.45f)),
                                )
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Box(
                                        Modifier.size(width = if (open) 12.dp else 6.dp, height = 6.dp).clip(CircleShape)
                                            .background(color.copy(alpha = if (open) 1f else 0.45f)),
                                    )
                                    PreviewLabel(color, width = 10.dp, alpha = if (open) 1f else 0.45f, height = 2.dp)
                                }
                            }
                        }
                    }
                }
            }
            if (!right) bar()
            Column(
                Modifier.weight(1f).padding(start = if (right) 8.dp else 0.dp, end = if (right) 0.dp else 8.dp, top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                repeat(4) { index ->
                    Box(
                        Modifier.height(4.dp).fillMaxWidth(if (index % 2 == 0) 0.9f else 0.65f).clip(CircleShape)
                            .background(color.copy(alpha = 0.35f)),
                    )
                }
            }
            if (right) bar()
        }
    }
}

@Composable
private fun MenuPreview(color: Color) {
    Column(
        modifier = Modifier.width(96.dp).clip(cardShapes.medium).background(color.copy(alpha = 0.08f)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(Modifier.padding(bottom = 4.dp)) { PreviewLabel(color, width = 36.dp, alpha = 1f, height = 6.dp) }
        repeat(2) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(2) { column ->
                    val open = row == 0 && column == 0
                    Box(
                        Modifier.weight(1f).height(18.dp)
                            .clip(cardShape(if (open) 8.dp else 3.dp))
                            .background(if (open) MaterialTheme.colorScheme.primary else color.copy(alpha = 0.2f)),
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
        BottomBarStyle.BLOCKS -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val tile = Modifier.weight(1f).height(32.dp)
            Box(tile.clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                PreviewIcon(Icons.Filled.Home, MaterialTheme.colorScheme.onPrimary)
            }
            PreviewIdleIcons.forEachIndexed { index, icon ->
                val end = if (index == PreviewIdleIcons.lastIndex) 12.dp else 3.dp
                val shape = cardShape(topStart = 3.dp, topEnd = end, bottomEnd = end, bottomStart = 3.dp)
                Box(tile.clip(shape).background(color.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    PreviewIcon(icon, color.copy(alpha = 0.6f))
                }
            }
        }
        BottomBarStyle.DOCK -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f, fill = false).shadow(2.dp, CircleShape).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) { PreviewIcon(Icons.Filled.Home, MaterialTheme.colorScheme.onPrimary) }
                PreviewIdleIcons.take(2).forEach { icon ->
                    Box(Modifier.size(width = 22.dp, height = 24.dp), contentAlignment = Alignment.Center) {
                        PreviewIcon(icon, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Box(
                Modifier.size(32.dp).shadow(2.dp, CircleShape).clip(CircleShape).background(MaterialTheme.colorScheme.primary).padding(3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                    PreviewIcon(Icons.Outlined.Album, MaterialTheme.colorScheme.onSurfaceVariant)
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

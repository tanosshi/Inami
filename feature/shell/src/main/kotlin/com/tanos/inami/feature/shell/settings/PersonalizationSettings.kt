package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.ui.platform.LocalContext
import com.tanos.inami.feature.widget.WidgetIntents
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ToggleButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextOverflow
import com.tanos.inami.designsystem.LocalReducedMotion
import com.tanos.inami.model.ReduceMotion
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.appFontFamily
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.TabIndicatorStyle
import com.tanos.inami.model.ActivityIndicatorStyle
import kotlin.math.roundToInt

private const val MaxSliderRadius = 32
private const val MaxCustomRadius = 48
private const val DefaultRadius = 16

@Composable
internal fun PersonalizationSettingsContent(
    appFont: AppFont,
    allowAutomaticFont: Boolean,
    cornerRadiusDp: Int?,
    tabIndicatorStyle: TabIndicatorStyle,
    activityIndicatorStyle: ActivityIndicatorStyle,
    expressiveVibrations: Boolean,
    reduceMotion: ReduceMotion,
    onOpenPlayerLook: () -> Unit,
    onAppFontChange: (AppFont) -> Unit,
    onCornerRadiusChange: (Int?) -> Unit,
    onTabIndicatorStyleChange: (TabIndicatorStyle) -> Unit,
    onActivityIndicatorStyleChange: (ActivityIndicatorStyle) -> Unit,
    onManageTabs: () -> Unit,
    onExpressiveVibrationsChange: (Boolean) -> Unit,
    onReduceMotionChange: (ReduceMotion) -> Unit,
) {
    SettingsSubheader("Appearance")
    AppFontRow(selected = appFont, allowAutomatic = allowAutomaticFont, onSelect = onAppFontChange)
    CornerRadiusCard(valueDp = cornerRadiusDp, onChange = onCornerRadiusChange)
    SettingsNavigationRow(
        icon = Icons.Filled.Dashboard,
        title = "Player look",
        subtitle = "Presets and layout, including Spotify, YouTube Music and Samsung Music players",
        onClick = onOpenPlayerLook,
        iconContainer = MaterialTheme.colorScheme.primaryContainer,
        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
    )
    val context = LocalContext.current
    SettingsNavigationRow(
        icon = Icons.Filled.Widgets,
        title = "Home screen widgets",
        subtitle = "Music widgets with your own layouts, colors, fonts, shapes and spinning covers",
        onClick = { context.startActivity(WidgetIntents.studio(context)) },
        iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
    )

    SettingsSubheader("Navigation")
    SettingsNavigationRow(
        icon = Icons.Filled.Tab,
        title = "Manage tabs",
        subtitle = "Show, hide and reorder library tabs",
        onClick = onManageTabs,
    )
    TabIndicatorStyleCard(selected = tabIndicatorStyle, onSelect = onTabIndicatorStyleChange)

    SettingsSubheader("Activity")
    ActivityIndicatorStyleCard(selected = activityIndicatorStyle, onSelect = onActivityIndicatorStyleChange)

    SettingsSubheader("Motion & haptics")
    ReduceMotionCard(selected = reduceMotion, onSelect = onReduceMotionChange)
    SwitchRow(
        title = "Expressive vibrations",
        subtitle = "High-fidelity haptic feedback for almost every interaction.",
        checked = expressiveVibrations,
        onCheckedChange = onExpressiveVibrationsChange,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReduceMotionCard(selected: ReduceMotion, onSelect: (ReduceMotion) -> Unit) {
    val haptic = LocalHapticController.current
    val calmNow = LocalReducedMotion.current
    val subtitle = when (selected) {
        ReduceMotion.SYSTEM -> if (calmNow) {
            "Following Android's Remove animations, which is on: motion is calm."
        } else {
            "Following Android's Remove animations, which is off: motion is expressive."
        }
        ReduceMotion.ON -> "Calm motion: no bounce, no looping decoration, quieter transitions."
        ReduceMotion.OFF -> "Expressive springs and ambient motion, whatever Android is set to."
    }
    val options = ReduceMotion.entries
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(title = "Reduce motion", subtitle = subtitle)
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            options.forEachIndexed { index, mode ->
                ToggleButton(
                    checked = mode == selected,
                    onCheckedChange = {
                        if (mode != selected) {
                            haptic.quickClick()
                            onSelect(mode)
                        }
                    },
                    shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics { role = Role.RadioButton },
                ) {
                    Text(
                        when (mode) {
                            ReduceMotion.SYSTEM -> "System"
                            ReduceMotion.ON -> "On"
                            ReduceMotion.OFF -> "Off"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun AppFontRow(selected: AppFont, allowAutomatic: Boolean, onSelect: (AppFont) -> Unit) {
    val haptic = LocalHapticController.current
    var expanded by remember { mutableStateOf(false) }
    val options = remember(allowAutomatic) {
        AppFont.entries.filterNot { it == AppFont.DEFAULT_SANS || !allowAutomatic && it == AppFont.AUTO }
    }
    SettingsNavigationRow(
        icon = Icons.Filled.TextFields,
        title = "Font",
        subtitle = "Typeface used across the app",
        onClick = { expanded = true },
        iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
        trailing = {
            Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        appFontLabel(selected),
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = appFontFamily(selected)),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    options.forEach { font ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    appFontLabel(font),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = appFontFamily(font)),
                                )
                            },
                            leadingIcon = {
                                if (font == selected) Icon(Icons.Filled.Check, null) else Spacer(Modifier.size(24.dp))
                            },
                            onClick = {
                                expanded = false
                                if (font != selected) {
                                    haptic.quickClick()
                                    onSelect(font)
                                }
                            },
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun CornerRadiusCard(valueDp: Int?, onChange: (Int?) -> Unit) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    var draft by remember { mutableStateOf<Float?>(null) }
    var showCustomDialog by remember { mutableStateOf(false) }
    val shown = draft?.roundToInt() ?: valueDp
    val sampleCorner by animateDpAsState((shown ?: DefaultRadius).coerceIn(0, MaxCustomRadius).dp, motion.fastSpatial(), label = "radiusSample")

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(sampleCorner.coerceIn(0.dp, 24.dp)))
                    .background(MaterialTheme.colorScheme.primaryContainer),
            )
            Column(Modifier.weight(1f)) {
                Text("Corner radius", style = MaterialTheme.typography.titleMedium)
                Text(
                    shown?.let { "$it dp" } ?: "Theme default",
                    style = MaterialTheme.typography.bodyMedium.tabularFigures(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { haptic.quickClick(); showCustomDialog = true }, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Filled.Edit, contentDescription = "Enter a custom radius")
            }
            IconButton(
                onClick = { haptic.quickClick(); onChange(null) },
                enabled = valueDp != null,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(Icons.Filled.RestartAlt, contentDescription = "Reset to theme default")
            }
        }
        Slider(
            value = draft ?: (valueDp ?: DefaultRadius).coerceIn(0, MaxSliderRadius).toFloat(),
            onValueChange = { raw ->
                val previous = draft?.roundToInt() ?: valueDp
                draft = raw
                if (raw.roundToInt() != previous) haptic.infiniteScrollTick()
            },
            // The whole theme rebuilds on a radius change, so it is written once the drag ends.
            onValueChangeFinished = {
                draft?.let { onChange(it.roundToInt()) }
                draft = null
            },
            valueRange = 0f..MaxSliderRadius.toFloat(),
            steps = MaxSliderRadius / 4 - 1,
            modifier = Modifier.padding(top = 4.dp).semantics { contentDescription = "Corner radius" },
        )
    }

    if (showCustomDialog) {
        var text by remember { mutableStateOf(valueDp?.toString().orEmpty()) }
        AlertDialog(
            onDismissRequest = { showCustomDialog = false },
            title = { Text("Custom corner radius") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter(Char::isDigit).take(2) },
                    label = { Text("Radius (dp)") },
                    supportingText = { Text("0 to $MaxCustomRadius dp") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        text.toIntOrNull()?.let { onChange(it.coerceIn(0, MaxCustomRadius)) }
                        showCustomDialog = false
                    },
                    enabled = text.toIntOrNull() != null,
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDialog = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun TabIndicatorStyleCard(selected: TabIndicatorStyle, onSelect: (TabIndicatorStyle) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(title = "Tab indicator", subtitle = "How the selected library tab is highlighted.")
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(TabIndicatorStyle.UNDERLINE, TabIndicatorStyle.PILL).forEach { style ->
                TabIndicatorTile(
                    style = style,
                    selected = style == selected,
                    onClick = { onSelect(style) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TabIndicatorTile(
    style: TabIndicatorStyle,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val container by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        motion.effects(),
        label = "tabTileContainer",
    )
    val content by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        motion.effects(),
        label = "tabTileContent",
    )
    val corner by animateDpAsState(if (selected) 12.dp else 20.dp, motion.fastSpatial(), label = "tabTileCorner")
    val shape = RoundedCornerShape(corner)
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
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.heightIn(min = 32.dp), contentAlignment = Alignment.Center) {
            TabIndicatorSample(style = style, color = content)
        }
        Text(
            if (style == TabIndicatorStyle.PILL) "Filled" else "Underline",
            style = MaterialTheme.typography.labelLarge,
            color = content,
        )
    }
}

@Composable
private fun TabIndicatorSample(style: TabIndicatorStyle, color: Color) {
    when (style) {
        TabIndicatorStyle.UNDERLINE -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Tab", style = MaterialTheme.typography.labelLarge, color = color)
            Spacer(Modifier.height(3.dp))
            Box(
                Modifier
                    .size(width = 34.dp, height = 3.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(color),
            )
        }
        TabIndicatorStyle.PILL -> Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(color.copy(alpha = 0.16f))
                .padding(horizontal = 14.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Tab", style = MaterialTheme.typography.labelLarge, color = color)
        }
    }
}

@Composable
private fun ActivityIndicatorStyleCard(selected: ActivityIndicatorStyle, onSelect: (ActivityIndicatorStyle) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(
            title = "Activity indicator",
            subtitle = "How downloads, scans, enrichment and upgrades show while they run.",
        )
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ActivityIndicatorStyle.entries.forEach { style ->
                ActivityIndicatorTile(
                    style = style,
                    selected = style == selected,
                    onClick = { onSelect(style) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Text(
            text = when (selected) {
                ActivityIndicatorStyle.FLOATING_BUTTON ->
                    "A floating button shows the busiest task and expands into a list of everything running."
                ActivityIndicatorStyle.PILL_AND_SHEET ->
                    "A small labelled pill opens a sheet with running, waiting and finished work."
                ActivityIndicatorStyle.MINI_PLAYER_STRIP ->
                    "A slim strip rides on top of the mini player. Without one, a pill takes its place."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ActivityIndicatorTile(
    style: ActivityIndicatorStyle,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val container by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        motion.effects(),
        label = "activityTileContainer",
    )
    val content by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        motion.effects(),
        label = "activityTileContent",
    )
    val corner by animateDpAsState(if (selected) 12.dp else 20.dp, motion.fastSpatial(), label = "activityTileCorner")
    val shape = RoundedCornerShape(corner)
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
            .padding(vertical = 16.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.height(36.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
            ActivityIndicatorSample(style = style, color = content)
        }
        Text(
            when (style) {
                ActivityIndicatorStyle.FLOATING_BUTTON -> "Button"
                ActivityIndicatorStyle.PILL_AND_SHEET -> "Pill"
                ActivityIndicatorStyle.MINI_PLAYER_STRIP -> "Strip"
            },
            style = MaterialTheme.typography.labelLarge,
            color = content,
        )
    }
}

@Composable
private fun ActivityIndicatorSample(style: ActivityIndicatorStyle, color: Color) {
    when (style) {
        ActivityIndicatorStyle.FLOATING_BUTTON -> Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(color.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(16.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(color),
            )
        }
        ActivityIndicatorStyle.PILL_AND_SHEET -> Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(color.copy(alpha = 0.16f))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("2 running", style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
        }
        ActivityIndicatorStyle.MINI_PLAYER_STRIP -> Column(
            modifier = Modifier.fillMaxWidth(0.8f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Box(Modifier.weight(2f).height(4.dp).clip(RoundedCornerShape(999.dp)).background(color))
                Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(999.dp)).background(color.copy(alpha = 0.5f)))
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(18.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(color.copy(alpha = 0.16f)),
            )
        }
    }
}

package com.tanos.inami.feature.shell.settings

import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ToggleButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextOverflow
import com.tanos.inami.model.ReduceMotion
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.tanos.inami.model.BottomBarStyle
import com.tanos.inami.model.NavMode
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
    navMode: NavMode,
    bottomBarStyle: BottomBarStyle,
    bottomBarLabels: Boolean,
    bottomBarAlbumBackdrop: Boolean,
    syncThemeToAlbum: Boolean,
    miniPlayerSkipButton: Boolean,
    miniPlayerPlayButtonFilled: Boolean,
    tabIndicatorStyle: TabIndicatorStyle,
    activityIndicatorStyle: ActivityIndicatorStyle,
    expressiveVibrations: Boolean,
    reduceMotion: ReduceMotion,
    onAppFontChange: (AppFont) -> Unit,
    onCornerRadiusChange: (Int?) -> Unit,
    onNavModeChange: (NavMode) -> Unit,
    onBottomBarStyleChange: (BottomBarStyle) -> Unit,
    onBottomBarLabelsChange: (Boolean) -> Unit,
    onBottomBarAlbumBackdropChange: (Boolean) -> Unit,
    onOpenThemeSettings: () -> Unit,
    onMiniPlayerSkipButtonChange: (Boolean) -> Unit,
    onMiniPlayerPlayButtonFilledChange: (Boolean) -> Unit,
    onTabIndicatorStyleChange: (TabIndicatorStyle) -> Unit,
    onActivityIndicatorStyleChange: (ActivityIndicatorStyle) -> Unit,
    onManageTabs: () -> Unit,
    onExpressiveVibrationsChange: (Boolean) -> Unit,
    onReduceMotionChange: (ReduceMotion) -> Unit,
    activityMutedUntilMs: Long = 0L,
    onUnmuteActivity: () -> Unit = {},
) {
    SettingsSubheader("Appearance")
    AppFontRow(selected = appFont, allowAutomatic = allowAutomaticFont, onSelect = onAppFontChange)
    CornerRadiusCard(valueDp = cornerRadiusDp, onChange = onCornerRadiusChange)
    LauncherIdentitySettings()

    SettingsSubheader("Navigation")
    NavigationLayoutCard(selected = navMode, onSelect = onNavModeChange)
    val motion = InamiMotion.current
    AnimatedContent(
        targetState = navMode == NavMode.BOTTOM,
        transitionSpec = {
            (fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()))
                .using(SizeTransform(clip = false) { _, _ -> motion.spatial() })
        },
        label = "navStyleCard",
    ) { bottom ->
        if (bottom) {
            BottomBarStyleCard(selected = bottomBarStyle, standardLabels = bottomBarLabels, onSelect = onBottomBarStyleChange)
        } else {
            TabIndicatorStyleCard(selected = tabIndicatorStyle, onSelect = onTabIndicatorStyleChange)
        }
    }
    val bottomNav = navMode == NavMode.BOTTOM
    AnimatedVisibility(
        visible = bottomNav && bottomBarStyle == BottomBarStyle.STANDARD,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.fastSpatial()),
    ) {
        SwitchRow(
            title = "Show tab labels",
            subtitle = "Names under the icons; off keeps icons only",
            checked = bottomBarLabels,
            onCheckedChange = onBottomBarLabelsChange,
        )
    }
    // Every layout draws a mini player, so this stays visible whatever the tabs are.
    Column {
        SwitchRow(
            title = "Match album cover",
            subtitle = when {
                navMode != NavMode.BOTTOM -> "Mini player takes the colours of the playing song's cover"
                bottomBarStyle == BottomBarStyle.FLOATING -> "Mini player and floating bar take the colours of the playing song's cover"
                else -> "Mini player and bar take the colours of the playing song's cover"
            },
            checked = bottomBarAlbumBackdrop,
            onCheckedChange = onBottomBarAlbumBackdropChange,
        )
        AnimatedVisibility(
            visible = bottomBarAlbumBackdrop && !syncThemeToAlbum,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.fastSpatial()),
        ) {
            AlbumCoverHintRow(onClick = onOpenThemeSettings)
        }
    }
    SettingsNavigationRow(
        icon = Icons.Filled.Tab,
        title = "Manage tabs",
        subtitle = "Show, hide and reorder library tabs",
        onClick = onManageTabs,
    )

    SettingsSubheader("Mini player")
    MiniPlayerLookPreview(skipButton = miniPlayerSkipButton, playButtonFilled = miniPlayerPlayButtonFilled)
    SwitchRow(
        title = "Skip button",
        subtitle = "Next button beside play; swiping the song still skips",
        checked = miniPlayerSkipButton,
        onCheckedChange = onMiniPlayerSkipButtonChange,
    )
    SwitchRow(
        title = "Play button background",
        subtitle = "Round tonal circle behind play and pause",
        checked = miniPlayerPlayButtonFilled,
        onCheckedChange = onMiniPlayerPlayButtonFilledChange,
    )

    SettingsSubheader("Activity")
    ActivityIndicatorStyleCard(selected = activityIndicatorStyle, onSelect = onActivityIndicatorStyleChange)
    if (com.tanos.inami.feature.shell.activity.rememberActivityMuted(activityMutedUntilMs)) {
        SettingsActionRow(
            title = "Activity indicator muted",
            subtitle = com.tanos.inami.feature.shell.activity.activityMuteSummary(activityMutedUntilMs),
            actionLabel = "Unmute",
            onClick = onUnmuteActivity,
        )
    }

    SettingsSubheader("Motion & haptics")
    ReduceMotionCard(selected = reduceMotion, onSelect = onReduceMotionChange)
    SwitchRow(
        title = "Expressive vibrations",
        checked = expressiveVibrations,
        onCheckedChange = onExpressiveVibrationsChange,
    )
}

@Composable
private fun AlbumCoverHintRow(onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                haptic.quickClick()
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "Works best with \u201CSync theme to album cover\u201D",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReduceMotionCard(selected: ReduceMotion, onSelect: (ReduceMotion) -> Unit) {
    val haptic = LocalHapticController.current
    val options = ReduceMotion.entries
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(title = "Reduce motion")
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
    var showSheet by rememberSaveable { mutableStateOf(false) }
    SettingsNavigationRow(
        icon = Icons.Filled.TextFields,
        title = "Font",
        subtitle = "Built-in typefaces, your own fonts, or the phone's",
        onClick = { haptic.quickClick(); showSheet = true },
        iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    appFontDisplayName(selected),
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = appFontFamily(selected)),
                    color = MaterialTheme.colorScheme.primary,
                )
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        },
    )
    if (showSheet) {
        AppFontSheet(
            selected = selected,
            allowAutomatic = allowAutomatic,
            onSelectBuiltIn = { font -> if (font != selected) onSelect(font) },
            onDismiss = { showSheet = false },
        )
    }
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
            InamiTooltip("Enter a custom radius") {
                IconButton(onClick = { haptic.quickClick(); showCustomDialog = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Edit, contentDescription = "Enter a custom radius")
                }
            }
            InamiTooltip("Reset to theme default") {
                IconButton(
                    onClick = { haptic.quickClick(); onChange(null) },
                    enabled = valueDp != null,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = "Reset to theme default")
                }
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
        SettingsTitleRow(title = "Tab indicator")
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
            subtitle = "How running tasks show",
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

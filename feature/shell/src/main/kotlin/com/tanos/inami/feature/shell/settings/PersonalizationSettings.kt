package com.tanos.inami.feature.shell.settings

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.tanos.inami.designsystem.component.InamiTooltip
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.role
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.activity.activityMuteSummary
import com.tanos.inami.feature.shell.activity.rememberActivityMuted
import com.tanos.inami.feature.shell.settings.home.ManageTabsSheet
import com.tanos.inami.model.AppSettings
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
import androidx.compose.runtime.LaunchedEffect
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.appFontFamily
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.TabIndicatorStyle
import com.tanos.inami.feature.shell.adaptive.supportsTwoPane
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
private const val DefaultRadius = 20

@Composable
internal fun LookAndFeelSettingsContent(settings: AppSettings, viewModel: SettingsViewModel) {
    SettingsSubheader(stringResource(R.string.settings_type_shape))
    AppFontRow(selected = settings.appFont, allowAutomatic = true, onSelect = viewModel::setAppFont)
    CornerRadiusCard(valueDp = settings.cornerRadiusDp, onChange = viewModel::setCornerRadiusDp)
    LauncherIdentitySettings()

    SettingsSubheader(stringResource(R.string.settings_motion_haptics))
    SettingsChoiceCard(
        title = stringResource(R.string.settings_reduce_motion),
        subtitle = when (settings.reduceMotion) {
            ReduceMotion.SYSTEM -> stringResource(R.string.settings_as_calm_or_lively_as_the_rest)
            ReduceMotion.ON -> stringResource(R.string.settings_things_fade_instead_of_moving)
            ReduceMotion.OFF -> stringResource(R.string.settings_always_moves_whatever_your_phone_is_set)
        },
        options = ReduceMotion.entries,
        selected = settings.reduceMotion,
        onSelect = viewModel::setReduceMotion,
        label = { mode ->
            when (mode) {
                ReduceMotion.SYSTEM -> "Like the phone"
                ReduceMotion.ON -> "On"
                ReduceMotion.OFF -> "Off"
            }
        },
    )
    SwitchRow(
        title = stringResource(R.string.settings_rich_haptics),
        subtitle = stringResource(R.string.settings_detailed_vibrations_on_most_taps),
        checked = settings.expressiveVibrationsEnabled,
        onCheckedChange = viewModel::setExpressiveVibrationsEnabled,
    )
}

/** Where the library tabs live, how they look, and which ones there are. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TabsSettingsContent(settings: AppSettings, viewModel: SettingsViewModel) {
    val haptic = LocalHapticController.current
    var managing by rememberSaveable { mutableStateOf(false) }
    if (managing) {
        ModalBottomSheet(
            onDismissRequest = { managing = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            ManageTabsSheet(
                enabled = settings.enabledTabs,
                onChange = viewModel::setEnabledTabs,
                onDismiss = { managing = false },
            )
        }
    }
    SettingsNavigationRow(
        icon = Icons.Filled.Tab,
        title = stringResource(R.string.settings_manage_tabs),
        subtitle = stringResource(R.string.settings_show_hide_and_reorder_library_tabs),
        onClick = {
            haptic.sectionOpen()
            managing = true
        },
    )
    if (supportsTwoPane()) {
        NavRailSideCard(selected = settings.navRailSide, onSelect = viewModel::setNavRailSide)
    } else {
        PhoneNavigationCards(
            navMode = settings.navMode,
            bottomBarStyle = settings.bottomBarStyle,
            bottomBarLabels = settings.bottomBarLabels,
            tabIndicatorStyle = settings.tabIndicatorStyle,
            onNavModeChange = viewModel::setNavMode,
            onBottomBarStyleChange = viewModel::setBottomBarStyle,
            onBottomBarLabelsChange = viewModel::setBottomBarLabels,
            onTabIndicatorStyleChange = viewModel::setTabIndicatorStyle,
        )
    }
}

/** How downloads, scans and other running tasks show; while they are muted, this is where to bring them back. */
@Composable
internal fun RunningTasksSettings(settings: AppSettings, viewModel: SettingsViewModel) {
    val mutedUntil = settings.activityIndicatorMutedUntilMs
    ActivityIndicatorStyleCard(selected = settings.activityIndicatorStyle, onSelect = viewModel::setActivityIndicatorStyle)
    if (rememberActivityMuted(mutedUntil)) {
        SettingsActionRow(
            title = stringResource(R.string.settings_running_tasks_are_muted),
            subtitle = activityMuteSummary(mutedUntil),
            actionLabel = stringResource(R.string.settings_unmute),
            onClick = { viewModel.setActivityIndicatorMutedUntil(0L) },
        )
    }
}

@Composable
private fun AppFontRow(selected: AppFont, allowAutomatic: Boolean, onSelect: (AppFont) -> Unit) {
    val haptic = LocalHapticController.current
    var showSheet by rememberSaveable { mutableStateOf(false) }
    SettingsNavigationRow(
        icon = Icons.Filled.TextFields,
        title = stringResource(R.string.settings_font),
        subtitle = appFontDisplayName(selected),
        onClick = { haptic.quickClick(); showSheet = true },
        trailing = {
            Text(
                stringResource(R.string.settings_aa),
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = appFontFamily(selected)),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clearAndSetSemantics { },
            )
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
    // The stored value arrives after the write, so keep the draft until it lands instead of flicking back.
    LaunchedEffect(valueDp) {
        if (draft != null && draft?.roundToInt() == valueDp) draft = null
    }
    val shown = draft?.roundToInt() ?: valueDp
    val sampleCorner by animateDpAsState((shown ?: DefaultRadius).coerceIn(0, MaxCustomRadius).dp, motion.fastSpatial(), label = "radiusSample")

    Column(Modifier.fillMaxWidth().then(searchTargetModifier("Corner radius"))) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(sampleCorner.coerceIn(0.dp, 24.dp)))
                    .background(MaterialTheme.colorScheme.primaryContainer),
            )
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_corner_radius), style = MaterialTheme.typography.titleMedium)
                Text(
                    shown?.let { "$it dp" } ?: stringResource(R.string.settings_theme_default),
                    style = MaterialTheme.typography.bodyMedium.tabularFigures(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            InamiTooltip(stringResource(R.string.settings_enter_a_custom_radius)) {
                IconButton(onClick = { haptic.quickClick(); showCustomDialog = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.settings_enter_a_custom_radius))
                }
            }
            InamiTooltip(stringResource(R.string.settings_reset_to_theme_default)) {
                IconButton(
                    onClick = { haptic.quickClick(); onChange(null) },
                    enabled = valueDp != null,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = stringResource(R.string.settings_reset_to_theme_default))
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
            onValueChangeFinished = { draft?.let { onChange(it.roundToInt()) } },
            valueRange = 0f..MaxSliderRadius.toFloat(),
            steps = MaxSliderRadius / 4 - 1,
            modifier = Modifier.padding(top = 4.dp).semantics { contentDescription = "Corner radius" },
        )
    }

    if (showCustomDialog) {
        var text by remember { mutableStateOf(valueDp?.toString().orEmpty()) }
        AlertDialog(
            onDismissRequest = { showCustomDialog = false },
            title = { Text(stringResource(R.string.settings_custom_corner_radius)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter(Char::isDigit).take(2) },
                    label = { Text(stringResource(R.string.settings_radius_dp)) },
                    supportingText = { Text(stringResource(R.string.settings_0_to_dp, MaxCustomRadius)) },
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
                ) { Text(stringResource(R.string.settings_apply)) }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDialog = false }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) }
            },
        )
    }
}

@Composable
private fun PhoneNavigationCards(
    navMode: NavMode,
    bottomBarStyle: BottomBarStyle,
    bottomBarLabels: Boolean,
    tabIndicatorStyle: TabIndicatorStyle,
    onNavModeChange: (NavMode) -> Unit,
    onBottomBarStyleChange: (BottomBarStyle) -> Unit,
    onBottomBarLabelsChange: (Boolean) -> Unit,
    onTabIndicatorStyleChange: (TabIndicatorStyle) -> Unit,
) {
    val motion = InamiMotion.current
    NavigationLayoutCard(selected = navMode, onSelect = onNavModeChange)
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
            title = stringResource(R.string.settings_show_tab_labels),
            subtitle = stringResource(R.string.settings_names_under_the_icons_off_keeps_icons),
            checked = bottomBarLabels,
            onCheckedChange = onBottomBarLabelsChange,
        )
    }
}

@Composable
private fun TabIndicatorStyleCard(selected: TabIndicatorStyle, onSelect: (TabIndicatorStyle) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(title = stringResource(R.string.settings_tab_indicator))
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
            if (style == TabIndicatorStyle.PILL) stringResource(R.string.settings_filled) else stringResource(R.string.settings_underline),
            style = MaterialTheme.typography.labelLarge,
            color = content,
        )
    }
}

@Composable
private fun TabIndicatorSample(style: TabIndicatorStyle, color: Color) {
    when (style) {
        TabIndicatorStyle.UNDERLINE -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.settings_tab), style = MaterialTheme.typography.labelLarge, color = color)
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
            Text(stringResource(R.string.settings_tab), style = MaterialTheme.typography.labelLarge, color = color)
        }
    }
}

@Composable
private fun ActivityIndicatorStyleCard(selected: ActivityIndicatorStyle, onSelect: (ActivityIndicatorStyle) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(
            title = stringResource(R.string.settings_show_running_tasks),
            subtitle = stringResource(R.string.settings_how_downloads_scans_and_imports_show),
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
                ActivityIndicatorStyle.FLOATING_BUTTON -> stringResource(R.string.settings_button)
                ActivityIndicatorStyle.PILL_AND_SHEET -> stringResource(R.string.settings_pill)
                ActivityIndicatorStyle.MINI_PLAYER_STRIP -> stringResource(R.string.settings_strip)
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
            Text(stringResource(R.string.settings_2_running), style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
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

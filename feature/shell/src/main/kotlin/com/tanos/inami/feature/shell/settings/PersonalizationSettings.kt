package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RoundedCorner
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.appFontFamily
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.partCorner
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.adaptive.supportsTwoPane
import com.tanos.inami.feature.shell.settings.home.ManageTabsSheet
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.BottomBarStyle
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.CornerSettings
import com.tanos.inami.model.NavMode
import com.tanos.inami.model.NavRailSide
import com.tanos.inami.model.ReduceMotion
import com.tanos.inami.model.SideNavStyle
import com.tanos.inami.model.TabIndicatorStyle
import com.tanos.inami.model.corners


@Composable
internal fun LookAndFeelSettingsContent(settings: AppSettings, viewModel: SettingsViewModel) {
    SettingsSubheader(stringResource(R.string.settings_type_shape))
    AppFontRow(selected = settings.appFont, allowAutomatic = true, onSelect = viewModel::setAppFont)
    CornersRow(settings.corners)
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
                ReduceMotion.SYSTEM -> "System"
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
            navRailSide = settings.navRailSide,
            sideNavStyle = settings.sideNavStyle,
            bottomBarStyle = settings.bottomBarStyle,
            bottomBarLabels = settings.bottomBarLabels,
            tabIndicatorStyle = settings.tabIndicatorStyle,
            onNavModeChange = viewModel::setNavMode,
            onNavRailSideChange = viewModel::setNavRailSide,
            onSideNavStyleChange = viewModel::setSideNavStyle,
            onBottomBarStyleChange = viewModel::setBottomBarStyle,
            onBottomBarLabelsChange = viewModel::setBottomBarLabels,
            onTabIndicatorStyleChange = viewModel::setTabIndicatorStyle,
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
private fun CornersRow(corners: CornerSettings) {
    val overall = corners.style?.label ?: stringResource(R.string.corners_dp, corners.general ?: CornerSettings.STANDARD)
    val own = corners.own.size
    SettingsNavigationRow(
        icon = Icons.Filled.RoundedCorner,
        title = stringResource(R.string.settings_corner_radius),
        subtitle = when {
            corners.isStandard -> stringResource(R.string.corners_row_note)
            own == 0 -> overall
            else -> pluralStringResource(R.plurals.corners_summary_own, own, overall, own)
        },
        onClick = LocalSettingsLinks.current.corners,
    )
}

@Composable
private fun PhoneNavigationCards(
    navMode: NavMode,
    navRailSide: NavRailSide,
    sideNavStyle: SideNavStyle,
    bottomBarStyle: BottomBarStyle,
    bottomBarLabels: Boolean,
    tabIndicatorStyle: TabIndicatorStyle,
    onNavModeChange: (NavMode) -> Unit,
    onNavRailSideChange: (NavRailSide) -> Unit,
    onSideNavStyleChange: (SideNavStyle) -> Unit,
    onBottomBarStyleChange: (BottomBarStyle) -> Unit,
    onBottomBarLabelsChange: (Boolean) -> Unit,
    onTabIndicatorStyleChange: (TabIndicatorStyle) -> Unit,
) {
    val motion = InamiMotion.current
    NavigationLayoutCard(selected = navMode, onSelect = onNavModeChange)
    AnimatedContent(
        targetState = navMode,
        transitionSpec = {
            (fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()))
                .using(SizeTransform(clip = false) { _, _ -> motion.spatial() })
        },
        label = "navStyleCard",
    ) { mode ->
        when (mode) {
            NavMode.BOTTOM ->
                BottomBarStyleCard(selected = bottomBarStyle, standardLabels = bottomBarLabels, onSelect = onBottomBarStyleChange)
            NavMode.TOP_AUXIO -> TabIndicatorStyleCard(selected = tabIndicatorStyle, onSelect = onTabIndicatorStyleChange)
            NavMode.SIDE -> SideNavStyleCard(
                selected = sideNavStyle,
                side = navRailSide,
                onSelect = onSideNavStyleChange,
                onSideChange = onNavRailSideChange,
            )
            NavMode.MENU -> NavMenuCard()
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
internal fun TabIndicatorSample(style: TabIndicatorStyle, color: Color) {
    when (style) {
        TabIndicatorStyle.UNDERLINE -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.settings_tab), style = MaterialTheme.typography.labelLarge, color = color)
            Spacer(Modifier.height(3.dp))
            Box(
                Modifier
                    .size(width = 34.dp, height = 3.dp)
                    .clip(badgeShape)
                    .background(color),
            )
        }
        TabIndicatorStyle.PILL -> Box(
            modifier = Modifier
                .clip(badgeShape)
                .background(color.copy(alpha = 0.16f))
                .padding(horizontal = 14.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.settings_tab), style = MaterialTheme.typography.labelLarge, color = color)
        }
        TabIndicatorStyle.HEADLINE -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.settings_tab),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = color,
                maxLines = 1,
            )
            Text(
                stringResource(R.string.settings_tab),
                style = MaterialTheme.typography.headlineSmall,
                color = color.copy(alpha = 0.45f),
                maxLines = 1,
            )
        }
        TabIndicatorStyle.CONNECTED -> Row(
            modifier = Modifier.height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(badgeShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.settings_tab),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
            val outer = partCorner(CornerPart.FLOATING_BAR)
            val inner = minOf(outer, 6.dp)
            Box(
                Modifier
                    .width(20.dp)
                    .fillMaxHeight()
                    .background(
                        color.copy(alpha = 0.16f),
                        RoundedCornerShape(topStart = inner, topEnd = outer, bottomEnd = outer, bottomStart = inner),
                    ),
            )
        }
    }
}

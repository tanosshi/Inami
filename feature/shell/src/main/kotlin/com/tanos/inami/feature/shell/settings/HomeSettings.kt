package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HearingDisabled
import androidx.compose.material.icons.rounded.HeartBroken
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.data.LastFmHistoryRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.ReorderHandle
import com.tanos.inami.designsystem.component.rememberReorderState
import com.tanos.inami.designsystem.component.reorderableRow
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.groupInnerCorner
import com.tanos.inami.designsystem.theme.groupRowShape
import com.tanos.inami.feature.library.R as LibraryR
import com.tanos.inami.feature.library.home.HomeHighlightsViewModel
import com.tanos.inami.feature.library.home.HomeMemoriesState
import com.tanos.inami.feature.library.home.HomeSectionAvailability
import com.tanos.inami.feature.library.home.HomeViewModel
import com.tanos.inami.feature.library.home.LastFmHomeViewModel
import com.tanos.inami.feature.library.home.ListeningMemoriesViewModel
import com.tanos.inami.feature.library.home.homeSectionAvailability
import com.tanos.inami.feature.library.home.styles.HomeStylePicker
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.GoalDefaults
import com.tanos.inami.model.HomeDataSource
import com.tanos.inami.model.HomeLayout
import com.tanos.inami.model.HomeRange
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.HomeSectionSetting
import com.tanos.inami.model.HomeStyle
import com.tanos.inami.model.LibraryTab
import com.tanos.inami.model.reset
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ProviderIds
import com.tanos.inami.provider.ui.LocalProviders
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class HomeSettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    historyRepository: LastFmHistoryRepository,
    youTubeMusicRepository: YouTubeMusicRepository,
) : ViewModel() {
    private val settings = settingsRepository.observeSettings()

    val layout: StateFlow<HomeLayout> = settings
        .map { it.homeLayout }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeLayout())

    val growing: StateFlow<Boolean> = settings
        .map { GoalDefaults.growsHome(it.homeLayout, it.goals) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val context: StateFlow<HomeSettingsContext> = combine(
        settings.map { it.enabledTabs }.distinctUntilChanged(),
        historyRepository.importState,
        youTubeMusicRepository.connection.map { it is YouTubeMusicConnection.Connected }.distinctUntilChanged(),
    ) { tabs, history, youTubeConnected ->
        HomeSettingsContext(
            homeTabEnabled = LibraryTab.HOME in tabs,
            lastFmHistory = history,
            youTubeConnected = youTubeConnected,
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeSettingsContext())

    fun move(from: Int, to: Int) = edit { layout ->
        val sections = layout.ordered.toMutableList()
        if (from !in sections.indices || to !in sections.indices) return@edit layout
        sections.add(to, sections.removeAt(from))
        layout.copy(sections = sections)
    }

    fun setStyle(style: HomeStyle) = edit { it.copy(style = style) }

    fun setVisible(section: HomeSection, visible: Boolean) = edit { it.withVisible(section, visible) }

    fun setSourceEnabled(source: HomeDataSource, enabled: Boolean) = edit { layout ->
        layout.copy(dataSources = if (enabled) layout.dataSources + source else layout.dataSources - source)
    }

    fun setNewReleaseSettings(settings: com.tanos.inami.model.NewReleaseSettings) = edit { it.copy(newReleases = settings) }

    fun setRange(section: HomeSection, range: HomeRange) = edit { it.copy(ranges = it.ranges + (section to range)) }

    fun enableHomeTab() {
        viewModelScope.launch {
            val tabs = settings.first().enabledTabs
            if (LibraryTab.HOME !in tabs) settingsRepository.setEnabledTabs(listOf(LibraryTab.HOME) + tabs)
        }
    }

    fun setGrowing(enabled: Boolean) {
        viewModelScope.launch {
            val goals = settings.first().goals
            settingsRepository.updateHomeLayout { layout ->
                // Back to the default where that is on anyway, so arranging Home later still stops it.
                val choice = if (enabled && !GoalDefaults.isArranged(layout, goals)) null else enabled
                layout.copy(growth = layout.growth.copy(choice = choice, fresh = layout.growth.fresh.takeIf { enabled }))
            }
        }
    }

    fun reset() = edit { it.reset() }

    private fun edit(transform: (HomeLayout) -> HomeLayout) {
        viewModelScope.launch { settingsRepository.updateHomeLayout(transform) }
    }
}

data class HomeSettingsContext(
    val homeTabEnabled: Boolean = true,
    val lastFmHistory: LastFmHistoryImportState = LastFmHistoryImportState.NotDownloaded,
    val youTubeConnected: Boolean = false,
    val loaded: Boolean = false,
)

/** Emits direct children of [SettingsGroupedColumn]. */
@Composable
internal fun HomeSettingsContent(
    onOpenCategory: (SettingsCategory, String?) -> Unit = { _, _ -> },
    viewModel: HomeSettingsViewModel = hiltViewModel(),
    homeViewModel: HomeViewModel = hiltViewModel(),
    lastFmHomeViewModel: LastFmHomeViewModel = hiltViewModel(),
    memoriesViewModel: ListeningMemoriesViewModel = hiltViewModel(),
    highlightsViewModel: HomeHighlightsViewModel = hiltViewModel(),
) {
    val layout by viewModel.layout.collectAsStateWithLifecycle()
    val growing by viewModel.growing.collectAsStateWithLifecycle()
    val context by viewModel.context.collectAsStateWithLifecycle()
    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val lastFmState by lastFmHomeViewModel.uiState.collectAsStateWithLifecycle()
    val onThisDay by memoriesViewModel.onThisDay.collectAsStateWithLifecycle()
    val highlights by highlightsViewModel.state.collectAsStateWithLifecycle()
    val sections = layout.ordered
    val availability = remember(sections, homeState, lastFmState, onThisDay, highlights) {
        val memories = HomeMemoriesState(onThisDay)
        sections.associate { it.section to homeSectionAvailability(it.section, homeState, lastFmState, memories, highlights) }
    }
    val providers = LocalProviders.current
    val tips = remember(layout, context, lastFmState.connected, availability, homeState.isLoaded, providers) {
        homeSettingsTips(layout, context, lastFmState.connected, availability, homeState.isLoaded, providers.has(ProviderIds.YOUTUBE))
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsTitleRow(title = stringResource(LibraryR.string.home_style), subtitle = stringResource(LibraryR.string.home_style_subtitle))
        HomeStylePicker(layout.style, viewModel::setStyle)
    }
    Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) {
        HomePreviewCard(
            sections = sections,
            availability = availability,
            loaded = homeState.isLoaded,
        )
    }
    if (tips.isNotEmpty()) {
        SettingsSubheader(stringResource(R.string.settings_suggestions))
        Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) {
            HomeTipList(
                tips = tips,
                onAction = { action ->
                    when (action) {
                        HomeTipAction.ENABLE_HOME_TAB -> viewModel.enableHomeTab()
                        HomeTipAction.OPEN_LAST_FM -> onOpenCategory(SettingsCategory.LAST_FM, null)
                        HomeTipAction.OPEN_YOUTUBE_MUSIC -> onOpenCategory(SettingsCategory.YOUTUBE_MUSIC, null)
                        HomeTipAction.RESET_LAYOUT -> viewModel.reset()
                        HomeTipAction.NONE -> Unit
                    }
                },
            )
        }
    }
    SettingsSubheader(stringResource(R.string.settings_where_picks_come_from))
    SettingsNote(stringResource(R.string.settings_add_sources_to_mix_in_songs_from))
    SwitchRow(
        icon = Icons.Rounded.LibraryMusic,
        title = stringResource(R.string.settings_your_library),
        subtitle = stringResource(R.string.settings_songs_on_this_device),
        checked = true,
        enabled = false,
        onCheckedChange = {},
    )
    HomeDataSource.entries.filter { source ->
        when (source) {
            HomeDataSource.STREAMED -> providers.supports(ProviderCapability.STREAM)
            HomeDataSource.YOUTUBE_MUSIC -> providers.has(ProviderIds.YOUTUBE)
            HomeDataSource.LAST_FM -> true
        }
    }.forEach { source ->
        SwitchRow(
            icon = source.icon,
            title = source.label,
            subtitle = sourceSubtitle(source, context, lastFmState.connected),
            checked = source in layout.dataSources,
            onCheckedChange = { viewModel.setSourceEnabled(source, it) },
        )
    }
    SettingsSubheader(stringResource(R.string.settings_sections))
    SwitchRow(
        icon = Icons.Rounded.Eco,
        title = stringResource(R.string.settings_grow_home_with_me),
        subtitle = stringResource(
            if (!growing && layout.growth.choice == null) R.string.settings_grow_home_arranged else R.string.settings_grow_home_description,
        ),
        checked = growing,
        onCheckedChange = viewModel::setGrowing,
    )
    SettingsNote(stringResource(R.string.settings_drag_to_reorder_tap_for_details_on))
    Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) {
        HomeSectionList(
            sections = sections,
            availability = availability,
            loaded = homeState.isLoaded,
            rangeOf = layout::rangeOf,
            onMove = viewModel::move,
            onVisibleChange = viewModel::setVisible,
            onRangeChange = viewModel::setRange,
        )
    }
    HomeNewReleaseSettings(
        settings = layout.newReleases,
        sectionVisible = layout.isVisible(HomeSection.NEW_RELEASES),
        onChange = viewModel::setNewReleaseSettings,
    )
    Box(Modifier.settingsRole(SettingsItemRole.PLAIN), contentAlignment = Alignment.CenterEnd) {
        val haptic = LocalHapticController.current
        TextButton(
            onClick = {
                haptic.quickClick()
                viewModel.reset()
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.settings_reset_to_the_default_layout))
        }
    }
}

private val HomeDataSource.icon: ImageVector
    get() = when (this) {
        HomeDataSource.STREAMED -> Icons.Rounded.Cloud
        HomeDataSource.LAST_FM -> LastFmLogo
        HomeDataSource.YOUTUBE_MUSIC -> YouTubeMusicLogo
    }

private fun sourceSubtitle(source: HomeDataSource, context: HomeSettingsContext, lastFmConnected: Boolean): String = when (source) {
    HomeDataSource.STREAMED -> source.description
    HomeDataSource.LAST_FM -> if (lastFmConnected) source.description else "Connect Last.fm to use your scrobbles"
    HomeDataSource.YOUTUBE_MUSIC -> if (context.youTubeConnected) source.description else "Connect YouTube Music to use your history"
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun HomeSectionList(
    sections: List<HomeSectionSetting>,
    availability: Map<HomeSection, HomeSectionAvailability>,
    loaded: Boolean,
    rangeOf: (HomeSection) -> HomeRange?,
    onMove: (Int, Int) -> Unit,
    onVisibleChange: (HomeSection, Boolean) -> Unit,
    onRangeChange: (HomeSection, HomeRange) -> Unit,
) {
    val reorder = rememberReorderState()
    var rowHeightPx by remember { mutableFloatStateOf(1f) }
    var expanded by rememberSaveable { mutableStateOf<HomeSection?>(null) }
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    // Dragging measures rows at their collapsed height, so an open row folds before it moves.
    LaunchedEffect(reorder.draggingIndex) { if (reorder.draggingIndex != null) expanded = null }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        sections.forEachIndexed { index, setting ->
            val section = setting.section
            val status = availability[section]
            val dragging = reorder.draggingIndex == index
            val open = expanded == section
            val container by animateColorAsState(
                when {
                    dragging -> MaterialTheme.colorScheme.secondaryContainer
                    open -> MaterialTheme.colorScheme.surfaceContainerHigh
                    else -> MaterialTheme.colorScheme.surfaceContainer
                },
                motion.effects(),
                label = "homeSectionRow",
            )
            val chevron by animateFloatAsState(if (open) 180f else 0f, motion.fastSpatial(), label = "homeSectionChevron")
            val range = rangeOf(section)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .reorderableRow(reorder, index)
                    .semantics { contentDescription = "${section.label}, ${if (setting.visible) "shown" else "hidden"}" },
                shape = groupRowShape(index == 0, index == sections.lastIndex, inner = groupInnerCorner(standard = 4.dp)),
                color = container,
                shadowElevation = if (dragging) 6.dp else 0.dp,
            ) {
                Column(Modifier.animateContentSize(motion.spatial())) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { if (!open) rowHeightPx = it.height.toFloat() }
                            .clickable(onClickLabel = if (open) stringResource(R.string.settings_hide_details) else stringResource(R.string.settings_show_details)) {
                                haptic.quickClick()
                                expanded = if (open) null else section
                            }
                            .padding(start = 8.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ReorderHandle(
                            state = reorder,
                            index = index,
                            count = sections.size,
                            rowHeightPx = rowHeightPx,
                            onMove = { from, to ->
                                haptic.quickClick()
                                onMove(from, to)
                            },
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                        Box(Modifier.alpha(if (setting.visible) 1f else 0.5f)) {
                            SettingsRowIcon(title = section.label, icon = sectionIcon(section))
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp, end = 4.dp)) {
                            val titleStyle = MaterialTheme.typography.titleMediumEmphasized
                            Text(
                                section.label,
                                style = titleStyle,
                                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = titleStyle.fontSize),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            SectionStatus(visible = setting.visible, status = status, loaded = loaded, range = range)
                        }
                        Icon(
                            Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 8.dp).rotate(chevron),
                        )
                        InamiSwitch(
                            checked = setting.visible,
                            onCheckedChange = {
                                haptic.toggleSwitch()
                                onVisibleChange(section, it)
                            },
                        )
                    }
                    if (open) {
                        SectionDetails(
                            section = section,
                            visible = setting.visible,
                            status = status,
                            loaded = loaded,
                            range = range,
                            onRangeChange = { picked ->
                                haptic.toggleSwitch()
                                onRangeChange(section, picked)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** One short line under the title, always readable on narrow phones; the reason lives in the details. */
@Composable
private fun SectionStatus(visible: Boolean, status: HomeSectionAvailability?, loaded: Boolean, range: HomeRange?) {
    val (label, color) = when {
        !visible -> "Hidden" to MaterialTheme.colorScheme.onSurfaceVariant
        !loaded || status == null || (status.checking && !status.ready) -> "Checking…" to MaterialTheme.colorScheme.onSurfaceVariant
        status.ready -> "On Home" to MaterialTheme.colorScheme.primary
        else -> "Waiting" to MaterialTheme.colorScheme.tertiary
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.size(6.dp))
        Text(
            text = if (range != null && visible) "$label · ${range.shortLabel}" else label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SectionDetails(
    section: HomeSection,
    visible: Boolean,
    status: HomeSectionAvailability?,
    loaded: Boolean,
    range: HomeRange?,
    onRangeChange: (HomeRange) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(section.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (visible && loaded && status != null && !status.ready && !status.checking) {
            Surface(shape = cardShapes.large, color = MaterialTheme.colorScheme.tertiaryContainer) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        stringResource(R.string.settings_not_on_home_yet, status.hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }
        }
        if (range != null) {
            Text(stringResource(R.string.settings_looks_at), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                HomeRange.entries.forEach { option ->
                    FilterChip(
                        selected = option == range,
                        onClick = { if (option != range) onRangeChange(option) },
                        label = { Text(option.label) },
                        leadingIcon = if (option == range) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                        } else {
                            null
                        },
                        shape = cardShapes.extraLargeIncreased,
                    )
                }
            }
            Text(
                stringResource(R.string.settings_time_range_for_homes_range_button, section.label),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun sectionIcon(section: HomeSection): ImageVector = when (section) {
    HomeSection.SHORTCUTS -> Icons.Rounded.TouchApp
    HomeSection.RELAXING_SOUNDS -> Icons.Rounded.Waves
    HomeSection.ON_THIS_DAY -> Icons.Rounded.Today
    HomeSection.SPEED_DIAL -> Icons.Rounded.Dashboard
    HomeSection.YOUR_WEEK -> Icons.Rounded.BarChart
    HomeSection.LINE_FOR_TODAY -> Icons.Rounded.FormatQuote
    HomeSection.FORGOTTEN_FAVOURITES -> Icons.Rounded.HeartBroken
    HomeSection.ALMOST_THERE -> Icons.Rounded.Flag
    HomeSection.MATCH_MY_PACE -> Icons.AutoMirrored.Rounded.DirectionsRun
    HomeSection.STILL_UNHEARD -> Icons.Rounded.HearingDisabled
    HomeSection.QUICK_PLAYLISTS -> Icons.AutoMirrored.Rounded.PlaylistPlay
    HomeSection.MADE_FOR_YOU -> Icons.Rounded.AutoAwesome
    HomeSection.QUICK_PICKS -> Icons.Rounded.Bolt
    HomeSection.TOP_ARTISTS -> Icons.Rounded.Person
    HomeSection.YOUR_TASTE -> Icons.Rounded.Tag
    HomeSection.RECENTLY_ADDED -> Icons.Rounded.History
    HomeSection.LAST_FM -> Icons.Rounded.GraphicEq
    HomeSection.NEW_RELEASES -> Icons.Rounded.NewReleases
}

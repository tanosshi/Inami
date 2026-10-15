package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Replay
import com.tanos.inami.feature.library.home.HomeMemoriesState
import com.tanos.inami.feature.library.home.ListeningMemoriesViewModel
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ReorderHandle
import com.tanos.inami.designsystem.component.rememberReorderState
import com.tanos.inami.designsystem.component.reorderableRow
import com.tanos.inami.feature.library.home.HomeSectionAvailability
import com.tanos.inami.feature.library.home.HomeViewModel
import com.tanos.inami.feature.library.home.LastFmHomeViewModel
import com.tanos.inami.feature.library.home.homeSectionAvailability
import com.tanos.inami.model.HomeLayout
import com.tanos.inami.model.HomeSection
import com.tanos.inami.model.HomeSectionSetting
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.data.LastFmHistoryRepository
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.model.HomeDataSource
import com.tanos.inami.model.LibraryTab
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.SmartDisplay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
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

    fun setVisible(section: HomeSection, visible: Boolean) = edit { layout ->
        layout.copy(sections = layout.ordered.map { if (it.section == section) it.copy(visible = visible) else it })
    }

    fun setSourceEnabled(source: HomeDataSource, enabled: Boolean) = edit { layout ->
        layout.copy(dataSources = if (enabled) layout.dataSources + source else layout.dataSources - source)
    }

    fun setNewReleaseSettings(settings: com.tanos.inami.model.NewReleaseSettings) = edit { it.copy(newReleases = settings) }

    fun enableHomeTab() {
        viewModelScope.launch {
            val tabs = settings.first().enabledTabs
            if (LibraryTab.HOME !in tabs) settingsRepository.setEnabledTabs(listOf(LibraryTab.HOME) + tabs)
        }
    }

    fun reset() = edit { HomeLayout(dataSources = it.dataSources) }

    private fun edit(transform: (HomeLayout) -> HomeLayout) {
        viewModelScope.launch { settingsRepository.setHomeLayout(transform(layout.value)) }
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
) {
    val layout by viewModel.layout.collectAsStateWithLifecycle()
    val context by viewModel.context.collectAsStateWithLifecycle()
    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val lastFmState by lastFmHomeViewModel.uiState.collectAsStateWithLifecycle()
    val onThisDay by memoriesViewModel.onThisDay.collectAsStateWithLifecycle()
    val rediscover by memoriesViewModel.rediscover.collectAsStateWithLifecycle()
    val sections = layout.ordered
    val availability = remember(sections, homeState, lastFmState, onThisDay, rediscover) {
        val memories = HomeMemoriesState(onThisDay, rediscover, onHideRediscover = {})
        sections.associate { it.section to homeSectionAvailability(it.section, homeState, lastFmState, memories) }
    }
    val tips = remember(layout, context, lastFmState.connected, availability, homeState.isLoaded) {
        homeSettingsTips(layout, context, lastFmState.connected, availability, homeState.isLoaded)
    }

    Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) {
        HomePreviewCard(
            sections = sections,
            availability = availability,
            state = homeState,
            loaded = homeState.isLoaded,
            showPlaceholders = layout.showPlaceholders,
        )
    }
    if (tips.isNotEmpty()) {
        SettingsSubheader("Suggestions")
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
    SettingsSubheader("Where picks come from")
    SettingsNote("Speed dial and Made for you always use your library. Add sources to mix in songs you love elsewhere.")
    HomeSourceRow(
        icon = Icons.Rounded.LibraryMusic,
        title = "Your library",
        subtitle = "Songs on this device and what you play here",
        checked = true,
        enabled = false,
        onCheckedChange = {},
    )
    HomeDataSource.entries.forEach { source ->
        HomeSourceRow(
            icon = source.icon,
            title = source.label,
            subtitle = sourceSubtitle(source, context, lastFmState.connected),
            checked = source in layout.dataSources,
            enabled = true,
            onCheckedChange = { viewModel.setSourceEnabled(source, it) },
        )
    }
    SettingsSubheader("Sections")
    SettingsNote("Drag to reorder. Switch a section off to hide it from Home.")
    Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) {
        HomeSectionList(
            sections = sections,
            availability = availability,
            loaded = homeState.isLoaded,
            onMove = viewModel::move,
            onVisibleChange = viewModel::setVisible,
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
            Text("Reset to the default layout")
        }
    }
}

@Composable
private fun HomeSourceRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsRowIcon(title = title, icon = icon)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = {
                haptic.toggleSwitch()
                onCheckedChange(it)
            },
        )
    }
}

private val HomeDataSource.icon: ImageVector
    get() = when (this) {
        HomeDataSource.STREAMED -> Icons.Rounded.Cloud
        HomeDataSource.LAST_FM -> Icons.Rounded.GraphicEq
        HomeDataSource.YOUTUBE_MUSIC -> Icons.Rounded.SmartDisplay
    }

private fun sourceSubtitle(source: HomeDataSource, context: HomeSettingsContext, lastFmConnected: Boolean): String = when (source) {
    HomeDataSource.STREAMED -> source.description
    HomeDataSource.LAST_FM -> if (lastFmConnected) source.description else "Connect Last.fm to use your scrobbles"
    HomeDataSource.YOUTUBE_MUSIC -> if (context.youTubeConnected) source.description else "Connect YouTube Music to use your history"
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomeSectionList(
    sections: List<HomeSectionSetting>,
    availability: Map<HomeSection, HomeSectionAvailability>,
    loaded: Boolean,
    onMove: (Int, Int) -> Unit,
    onVisibleChange: (HomeSection, Boolean) -> Unit,
) {
    val reorder = rememberReorderState()
    var rowHeightPx by remember { mutableFloatStateOf(1f) }
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        sections.forEachIndexed { index, setting ->
            val section = setting.section
            val status = availability[section]
            val dragging = reorder.draggingIndex == index
            val container by animateColorAsState(
                when {
                    dragging -> MaterialTheme.colorScheme.secondaryContainer
                    else -> MaterialTheme.colorScheme.surfaceContainer
                },
                motion.effects(),
                label = "homeSectionRow",
            )
            val top = if (index == 0) 28.dp else 6.dp
            val bottom = if (index == sections.lastIndex) 28.dp else 6.dp
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .reorderableRow(reorder, index)
                    .onSizeChanged { rowHeightPx = it.height.toFloat() }
                    .semantics { contentDescription = "${section.label}, ${if (setting.visible) "shown" else "hidden"}" },
                shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
                color = container,
                shadowElevation = if (dragging) 6.dp else 0.dp,
            ) {
                Row(
                    modifier = Modifier.padding(start = 8.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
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
                    Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
                        Text(section.label, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            section.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        SectionStatus(visible = setting.visible, status = status, loaded = loaded)
                    }
                    Switch(
                        checked = setting.visible,
                        onCheckedChange = {
                            haptic.toggleSwitch()
                            onVisibleChange(section, it)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionStatus(visible: Boolean, status: HomeSectionAvailability?, loaded: Boolean) {
    val (label, color) = when {
        !visible -> "Hidden" to MaterialTheme.colorScheme.onSurfaceVariant
        !loaded || status == null -> "Checking…" to MaterialTheme.colorScheme.onSurfaceVariant
        status.ready -> "Showing now" to MaterialTheme.colorScheme.primary
        else -> "Not showing yet · ${status.hint}" to MaterialTheme.colorScheme.tertiary
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.size(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private fun sectionIcon(section: HomeSection): ImageVector = when (section) {
    HomeSection.SHORTCUTS -> Icons.Rounded.TouchApp
    HomeSection.ON_THIS_DAY -> Icons.Rounded.Today
    HomeSection.REDISCOVER -> Icons.Rounded.Replay
    HomeSection.SPEED_DIAL -> Icons.Rounded.Dashboard
    HomeSection.QUICK_PLAYLISTS -> Icons.AutoMirrored.Rounded.PlaylistPlay
    HomeSection.MADE_FOR_YOU -> Icons.Rounded.AutoAwesome
    HomeSection.QUICK_PICKS -> Icons.Rounded.Bolt
    HomeSection.TOP_ARTISTS -> Icons.Rounded.Person
    HomeSection.YOUR_TASTE -> Icons.Rounded.Tag
    HomeSection.RECENTLY_ADDED -> Icons.Rounded.History
    HomeSection.LAST_FM -> Icons.Rounded.GraphicEq
    HomeSection.NEW_RELEASES -> Icons.Rounded.NewReleases
}

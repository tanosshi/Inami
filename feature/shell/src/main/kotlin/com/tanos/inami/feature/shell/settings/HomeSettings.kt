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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class HomeSettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    val layout: StateFlow<HomeLayout> = settingsRepository.observeSettings()
        .map { it.homeLayout }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeLayout())

    fun move(from: Int, to: Int) = edit { layout ->
        val sections = layout.ordered.toMutableList()
        if (from !in sections.indices || to !in sections.indices) return@edit layout
        sections.add(to, sections.removeAt(from))
        layout.copy(sections = sections)
    }

    fun setVisible(section: HomeSection, visible: Boolean) = edit { layout ->
        layout.copy(sections = layout.ordered.map { if (it.section == section) it.copy(visible = visible) else it })
    }

    fun reset() = edit { HomeLayout() }

    private fun edit(transform: (HomeLayout) -> HomeLayout) {
        viewModelScope.launch { settingsRepository.setHomeLayout(transform(layout.value)) }
    }
}

/** Emits direct children of [SettingsGroupedColumn]. */
@Composable
internal fun HomeSettingsContent(
    viewModel: HomeSettingsViewModel = hiltViewModel(),
    homeViewModel: HomeViewModel = hiltViewModel(),
    lastFmHomeViewModel: LastFmHomeViewModel = hiltViewModel(),
    memoriesViewModel: ListeningMemoriesViewModel = hiltViewModel(),
) {
    val layout by viewModel.layout.collectAsStateWithLifecycle()
    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val lastFmState by lastFmHomeViewModel.uiState.collectAsStateWithLifecycle()
    val onThisDay by memoriesViewModel.onThisDay.collectAsStateWithLifecycle()
    val rediscover by memoriesViewModel.rediscover.collectAsStateWithLifecycle()
    val sections = layout.ordered
    val availability = remember(sections, homeState, lastFmState, onThisDay, rediscover) {
        val memories = HomeMemoriesState(onThisDay, rediscover, onHideRediscover = {})
        sections.associate { it.section to homeSectionAvailability(it.section, homeState, lastFmState, memories) }
    }

    Box(Modifier.settingsRole(SettingsItemRole.PLAIN)) {
        HomePreviewCard(sections, availability, homeState.isLoaded, layout.showPlaceholders)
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomePreviewCard(
    sections: List<HomeSectionSetting>,
    availability: Map<HomeSection, HomeSectionAvailability>,
    loaded: Boolean,
    showPlaceholders: Boolean,
) {
    val visible = sections.filter { it.visible }
    val ready = visible.count { availability[it.section]?.ready == true }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(
                    modifier = Modifier.size(56.dp).background(MaterialTheme.colorScheme.primary, MaterialShapes.SoftBurst.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "$ready",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text("Your Home right now", style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(
                        text = when {
                            !loaded -> "Checking what your listening can fill…"
                            visible.isEmpty() -> "Every section is hidden. Home only shows the greeting."
                            ready == visible.size -> "All ${visible.size} sections you picked have something to show."
                            showPlaceholders -> "$ready of ${visible.size} sections are filled; the rest show a hint until there's data."
                            else -> "$ready of ${visible.size} sections are filled; empty ones stay hidden."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                visible.forEach { setting ->
                    val filled = availability[setting.section]?.ready == true
                    Surface(
                        shape = CircleShape,
                        color = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    ) {
                        Text(
                            setting.section.label,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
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
        else -> "Waiting for data · ${status.hint}" to MaterialTheme.colorScheme.tertiary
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
}

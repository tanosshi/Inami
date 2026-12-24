package com.tanos.inami.provider.soulseek.ui.community

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiSearchField
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.model.SoulseekStanding
import com.tanos.inami.provider.soulseek.share.ShareCandidate
import com.tanos.inami.provider.soulseek.share.SharePhase
import com.tanos.inami.provider.soulseek.share.ShareQuality
import com.tanos.inami.provider.soulseek.share.SoulseekShareIndex
import com.tanos.inami.provider.soulseek.share.SoulseekShareSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

internal enum class SongFilter(val label: String) { ALL("All"), SHARED("Shared"), LEFT_OUT("Left out") }

@Immutable
internal data class SongRow(
    val candidate: ShareCandidate,
    val title: String,
    val folder: String,
    val quality: String,
    val shared: Boolean,
    val chosen: Boolean,
)

internal data class SharedSongsUiState(
    val loading: Boolean = true,
    val scanning: Boolean = false,
    val rows: List<SongRow> = emptyList(),
    val total: Int = 0,
    val shared: Int = 0,
    val chosen: Int = 0,
    /** Downloads shared for now, which nobody can switch off one by one. */
    val starters: List<SongRow> = emptyList(),
)

@OptIn(FlowPreview::class)
@HiltViewModel
internal class SoulseekSharedSongsViewModel @Inject constructor(
    private val index: SoulseekShareIndex,
    private val settings: SoulseekShareSettings,
) : ViewModel() {
    val query = MutableStateFlow("")
    val filter = MutableStateFlow(SongFilter.ALL)

    val state: StateFlow<SharedSongsUiState> = combine(
        index.candidates,
        settings.config.map { it.excludedFiles to it.includedFiles }.distinctUntilChanged(),
        query.debounce(QUERY_DEBOUNCE_MS).map { it.trim().lowercase() }.distinctUntilChanged(),
        filter,
        combine(index.state.map { it.phase == SharePhase.SCANNING }.distinctUntilChanged(), index.starters, ::Pair),
    ) { found, _, needle, filter, (scanning, starters) ->
        val starterRows = if (filter == SongFilter.LEFT_OUT) {
            emptyList()
        } else {
            starters.filter { needle.isEmpty() || it.lowerPath.contains(needle) }
                .map { ShareCandidate(it, meetsBar = true).toRow(shared = true, chosen = false) }
        }
        if (found == null) {
            return@combine SharedSongsUiState(
                loading = starters.isEmpty(),
                scanning = scanning,
                total = starters.size,
                shared = starters.size,
                starters = starterRows,
            )
        }
        val config = settings.config.value
        var shared = 0
        var chosen = 0
        val rows = ArrayList<SongRow>()
        found.forEach { candidate ->
            val isShared = index.isShared(candidate, config)
            val differs = isShared != candidate.meetsBar
            if (isShared) shared++
            if (differs) chosen++
            val keep = when (filter) {
                SongFilter.ALL -> true
                SongFilter.SHARED -> isShared
                SongFilter.LEFT_OUT -> !isShared
            }
            if (keep && (needle.isEmpty() || candidate.entry.lowerPath.contains(needle))) {
                rows += candidate.toRow(isShared, differs)
            }
        }
        rows.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER, SongRow::folder).thenBy(String.CASE_INSENSITIVE_ORDER, SongRow::title))
        SharedSongsUiState(
            loading = false,
            scanning = scanning,
            rows = rows,
            total = found.size + starters.size,
            shared = shared + starters.size,
            chosen = chosen,
            starters = starterRows,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SharedSongsUiState())

    fun setShared(row: SongRow, shared: Boolean) = index.setShared(row.candidate, shared)

    fun setAll(rows: List<SongRow>, shared: Boolean) {
        val targets = rows.filter { it.shared != shared }.map(SongRow::candidate)
        if (targets.isNotEmpty()) index.setShared(targets, shared)
    }

    fun resetChoices() = settings.update { it.copy(excludedFiles = emptySet(), includedFiles = emptySet()) }

    private fun ShareCandidate.toRow(shared: Boolean, chosen: Boolean): SongRow {
        val path = entry.virtualPath
        val extension = path.substringAfterLast('.', "").lowercase()
        val quality = when {
            ShareQuality.isLossless(extension) -> extension.uppercase()
            entry.kbps > 0 -> "${extension.uppercase()} · ${entry.kbps} kbps"
            else -> "${extension.uppercase()} · bitrate unknown"
        }
        return SongRow(
            candidate = this,
            title = path.substringAfterLast('\\').substringBeforeLast('.'),
            folder = path.substringBeforeLast('\\').replace("\\", " / "),
            quality = if (meetsBar) quality else "$quality · under the bar",
            shared = shared,
            chosen = chosen,
        )
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val QUERY_DEBOUNCE_MS = 150L
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoulseekSharedSongsScreen(
    onNavigateUp: () -> Unit,
    viewModel: SoulseekSharedSongsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Shared songs", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                subtitle = {
                    Text(
                        if (state.loading) "Counting" else "${formatCount(state.shared)} of ${formatCount(state.total)} shared",
                        maxLines = 1,
                    )
                },
                navigationIcon = { BackButton(onNavigateUp) },
                actions = {
                    Box {
                        InamiTooltip("More") {
                            IconButton(
                                onClick = {
                                    haptic.quickClick()
                                    menuOpen = true
                                },
                                enabled = state.rows.isNotEmpty() || state.chosen > 0,
                                shapes = IconButtonDefaults.shapes(),
                            ) { Icon(Icons.Rounded.MoreVert, contentDescription = "More") }
                        }
                        InamiDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            InamiDropdownMenuItem(
                                text = "Share all shown",
                                onClick = {
                                    menuOpen = false
                                    haptic.toggleSwitch()
                                    viewModel.setAll(state.rows, shared = true)
                                },
                                leadingIcon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null) },
                                enabled = state.rows.any { !it.shared },
                            )
                            InamiDropdownMenuItem(
                                text = "Leave out all shown",
                                onClick = {
                                    menuOpen = false
                                    haptic.toggleSwitch()
                                    viewModel.setAll(state.rows, shared = false)
                                },
                                leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null) },
                                enabled = state.rows.any { it.shared },
                            )
                            InamiDropdownMenuItem(
                                text = "Back to the quality bar",
                                onClick = {
                                    menuOpen = false
                                    haptic.toggleSwitch()
                                    viewModel.resetChoices()
                                },
                                leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
                                enabled = state.chosen > 0,
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            when {
                state.loading && state.scanning -> Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    LoadingIndicator(Modifier.size(48.dp))
                    Text(
                        "Reading your folders",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                state.loading -> InamiEmptyState(
                    message = "No songs yet",
                    icon = Icons.Rounded.LibraryMusic,
                    hint = "Pick a music folder in Sharing, or download something from Soulseek.",
                    modifier = Modifier.fillMaxSize(),
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize().widthIn(max = CommunityContentMaxWidth),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
                ) {
                    item(key = "controls", contentType = "controls") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                            RuleCard(state)
                            InamiSearchField(
                                query = query,
                                onQueryChange = { viewModel.query.value = it },
                                placeholder = "Search songs and folders",
                            )
                            InamiConnectedChoiceGroup(
                                options = SongFilter.entries,
                                selected = filter,
                                onSelect = { viewModel.filter.value = it },
                                label = SongFilter::label,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    if (state.starters.isNotEmpty()) {
                        item(key = "startersHeader", contentType = "header") { SegmentedListHeader("Your Soulseek downloads") }
                        itemsIndexed(
                            state.starters,
                            key = { _, row -> "starter:${row.candidate.entry.location}" },
                            contentType = { _, _ -> "starter" },
                        ) { index, row -> StarterItem(row, index, state.starters.size) }
                        item(key = "startersNote", contentType = "note") {
                            Text(
                                "Shared until ${SoulseekStanding.SONGS_TO_SHARE} songs are your own. Deleting a song, or turning " +
                                    "Soulseek off, ends it.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                            )
                        }
                        if (state.rows.isNotEmpty()) {
                            item(key = "ownHeader", contentType = "header") { SegmentedListHeader("Your folders") }
                        }
                    }
                    if (state.rows.isEmpty() && state.starters.isEmpty()) {
                        item(key = "empty", contentType = "empty") {
                            InamiEmptyState(
                                message = if (query.isBlank()) "Nothing here" else "No songs match",
                                icon = if (query.isBlank()) Icons.Rounded.FilterList else Icons.Rounded.SearchOff,
                                hint = if (query.isBlank()) "Try another filter." else "Search looks at song and folder names.",
                                modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
                            )
                        }
                    }
                    itemsIndexed(state.rows, key = { _, row -> row.candidate.entry.location }, contentType = { _, _ -> "song" }) { index, row ->
                        SongItem(
                            row = row,
                            index = index,
                            count = state.rows.size,
                            onSharedChange = { viewModel.setShared(row, it) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RuleCard(state: SharedSongsUiState) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 12.dp, bottomStart = 12.dp, bottomEnd = 32.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ShapeBadge(MaterialShapes.Cookie7Sided.toShape(), colors.tertiaryContainer) {
                Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = colors.onTertiaryContainer)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("The quality bar picks first", style = MaterialTheme.typography.titleSmallEmphasized)
                Text(
                    "Lossless, MP3 and AAC from ${ShareQuality.MIN_MP3_KBPS} kbps, Opus and Ogg from ${ShareQuality.MIN_OPEN_LOSSY_KBPS} kbps. " +
                        if (state.chosen > 0) "You changed ${formatCount(state.chosen)}." else "Flip any song to change it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StarterItem(row: SongRow, index: Int, count: Int) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(index = index, count = count) {
        ShapeBadge(MaterialShapes.Cookie6Sided.toShape(), colors.primaryContainer) {
            Icon(
                Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = colors.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
        RowTexts(row.title, row.quality, Modifier.weight(1f))
        Icon(Icons.Rounded.CloudUpload, contentDescription = "Shared", tint = colors.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SongItem(row: SongRow, index: Int, count: Int, onSharedChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val badge by animateColorAsState(if (row.shared) colors.primaryContainer else colors.surfaceContainerHighest, motion.effects(), label = "songBadge")
    val toggle = {
        haptic.toggleSwitch()
        onSharedChange(!row.shared)
    }
    SegmentedListItem(
        index = index,
        count = count,
        onClick = toggle,
        onClickLabel = if (row.shared) "Leave out ${row.title}" else "Share ${row.title}",
        containerColor = if (row.shared) colors.surfaceContainer else colors.surfaceContainerLow,
    ) {
        ShapeBadge(
            if (row.shared) MaterialShapes.Cookie6Sided.toShape() else MaterialShapes.Square.toShape(),
            badge,
            size = 40.dp,
        ) {
            Icon(
                if (row.shared) Icons.Rounded.LibraryMusic else Icons.Rounded.MusicOff,
                contentDescription = null,
                tint = if (row.shared) colors.onPrimaryContainer else colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                row.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (row.shared) colors.onSurface else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(row.folder, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.quality,
                    style = MaterialTheme.typography.labelSmallEmphasized,
                    color = if (row.candidate.meetsBar) colors.primary else colors.tertiary,
                )
                if (row.chosen) {
                    Text("· your pick", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
            }
        }
        Switch(checked = row.shared, onCheckedChange = { toggle() })
    }
}

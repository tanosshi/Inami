package com.tanos.inami.feature.shell.shells

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.feature.library.browse.LibraryEntityType
import com.tanos.inami.feature.library.browse.LibrarySortFilterSheet
import com.tanos.inami.feature.library.browse.LibraryViewModel
import com.tanos.inami.feature.library.browse.TrackSelectionController
import com.tanos.inami.feature.shell.nav.SettingsCategoryDetail
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsSearchId

/** Where someone can fill in what "Usually played now" needs. */
internal val HabitDataSettings = SettingsCategoryDetail(SettingsCategory.LIBRARY, SettingsSearchId.USUALLY_PLAYED_NOW.name)

/** Takes the place of the title bar while songs are selected. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TrackSelectionTopBar(selection: TrackSelectionController) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    TopAppBar(
        navigationIcon = {
            InamiTooltip("Close selection") {
                IconButton(onClick = { haptic.sectionClose(); selection.clear() }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Close, contentDescription = "Close selection")
                }
            }
        },
        title = {
            AnimatedContent(
                targetState = selection.selectedIds.size,
                transitionSpec = {
                    val up = targetState > initialState
                    (slideInVertically(motion.fastSpatial()) { if (up) it else -it } + fadeIn(motion.fastEffects())) togetherWith
                        (slideOutVertically(motion.fastSpatial()) { if (up) -it else it } + fadeOut(motion.fastEffects()))
                },
                label = "selectionCount",
            ) { count ->
                Text(
                    text = "$count selected",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        actions = {
            val selectAllLabel = if (selection.allSelected) "Deselect all tracks" else "Select all tracks"
            InamiTooltip(selectAllLabel) {
                IconToggleButton(
                    checked = selection.allSelected,
                    onCheckedChange = { checked ->
                        haptic.toggleSwitch()
                        if (checked) selection.selectAll() else selection.clear()
                    },
                    shapes = IconButtonDefaults.toggleableShapes(),
                ) {
                    Icon(
                        imageVector = if (selection.allSelected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                        contentDescription = selectAllLabel,
                    )
                }
            }
        },
    )
}

/** [active] puts a dot on the button: the list is not in its usual order, or not complete. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SortFilterAction(active: Boolean, onClick: () -> Unit) {
    val motion = InamiMotion.current
    InamiTooltip("Sort and filter") {
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            BadgedBox(
                badge = {
                    AnimatedVisibility(
                        visible = active,
                        enter = scaleIn(motion.fastSpatial()),
                        exit = scaleOut(motion.fastSpatial()),
                    ) { Badge() }
                },
            ) {
                Icon(
                    Icons.Filled.FilterList,
                    contentDescription = if (active) "Sort and filter, filters active" else "Sort and filter",
                )
            }
        }
    }
}

/** The sort and filter sheet of one library page, with what only that page can be filtered by. */
@Composable
internal fun LibrarySortFilterHost(
    entityType: LibraryEntityType,
    viewModel: LibraryViewModel,
    onFixHabitData: () -> Unit,
    onDismiss: () -> Unit,
) {
    val playlists = entityType == LibraryEntityType.PLAYLISTS
    val current by (if (playlists) viewModel.playlistSortFilterState else viewModel.sortFilterState).collectAsStateWithLifecycle()
    val skipAwareRanking by viewModel.skipAwareRanking.collectAsStateWithLifecycle()
    val habitReadiness by viewModel.habitReadiness.collectAsStateWithLifecycle()
    LibrarySortFilterSheet(
        entityType = entityType,
        current = current,
        onApply = if (playlists) viewModel::applyPlaylistSortFilter else viewModel::applySortFilter,
        skipAwareRanking = skipAwareRanking,
        habitReadiness = habitReadiness,
        onFixHabitData = onFixHabitData,
        years = when (entityType) {
            LibraryEntityType.TRACKS -> viewModel.songYears.collectAsStateWithLifecycle().value
            LibraryEntityType.ALBUMS -> viewModel.albumYears.collectAsStateWithLifecycle().value
            else -> null
        },
        onDismiss = onDismiss,
    )
}

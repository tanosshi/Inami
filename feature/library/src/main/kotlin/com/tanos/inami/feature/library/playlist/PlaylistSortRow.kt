package com.tanos.inami.feature.library.playlist

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.connectedButtonShapes
import com.tanos.inami.model.PlaylistSort
import com.tanos.inami.model.PlaylistSortField

/** What the playlist is sorted by, which opens the choices, next to its direction, which flips in place. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlaylistSortRow(
    sort: PlaylistSort,
    onSort: (PlaylistSort) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    var choosing by remember { mutableStateOf(false) }
    val arrowTurn by animateFloatAsState(
        targetValue = if (sort.descending) 180f else 0f,
        animationSpec = InamiMotion.current.fastSpatial(),
        label = "playlistSortDirection",
    )
    Row(
        modifier = modifier.widthIn(max = 480.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        ToggleButton(
            checked = sort.field != PlaylistSortField.PLAYLIST_ORDER,
            onCheckedChange = {
                haptic.quickClick()
                choosing = true
            },
            enabled = enabled,
            shapes = connectedButtonShapes(0, 1),
            contentPadding = SortButtonPadding,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .semantics {
                    role = Role.Button
                    contentDescription = "Sorted by ${sort.field.label.lowercase()}. Change sorting"
                },
        ) {
            Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
            SortButtonLabel(sort.field.label)
        }
        ToggleButton(
            checked = sort.descending,
            onCheckedChange = { descending ->
                haptic.toggleSwitch()
                onSort(sort.copy(descending = descending))
            },
            enabled = enabled,
            shapes = connectedButtonShapes(1, 1),
            contentPadding = SortButtonPadding,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .semantics { contentDescription = "${sort.directionLabel}. Reverse order" },
        ) {
            Icon(
                Icons.Rounded.ArrowDownward,
                contentDescription = null,
                modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = arrowTurn },
            )
            SortButtonLabel(sort.directionLabel)
        }
    }
    if (choosing) PlaylistSortSheet(sort = sort, onSort = onSort, onDismiss = { choosing = false })
}

@Composable
private fun SortButtonLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 6.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlaylistSortSheet(sort: PlaylistSort, onSort: (PlaylistSort) -> Unit, onDismiss: () -> Unit) {
    val haptic = LocalHapticController.current
    LaunchedEffect(Unit) { haptic.sectionOpen() }
    ModalBottomSheet(
        onDismissRequest = {
            haptic.sectionClose()
            onDismiss()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            Text(
                text = "Sort songs",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier
                    .padding(start = 8.dp, end = 8.dp, bottom = 16.dp)
                    .semantics { heading() },
            )
            Column(
                modifier = Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
            ) {
                PlaylistSortField.entries.forEachIndexed { index, field ->
                    SortFieldRow(
                        field = field,
                        selected = field == sort.field,
                        index = index,
                        onClick = {
                            if (field != sort.field) {
                                haptic.quickClick()
                                onSort(PlaylistSort(field))
                            }
                        },
                    )
                }
            }
            InamiConnectedChoiceGroup(
                options = SortDirections,
                selected = sort.descending,
                onSelect = { descending -> onSort(sort.copy(descending = descending)) },
                label = { descending -> sort.copy(descending = descending).directionLabel },
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            )
        }
    }
}

@Composable
private fun SortFieldRow(field: PlaylistSortField, selected: Boolean, index: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val content = if (selected) colors.onSecondaryContainer else colors.onSurface
    SegmentedListItem(
        index = index,
        count = PlaylistSortField.entries.size,
        onClick = onClick,
        containerColor = if (selected) colors.secondaryContainer else colors.surfaceContainerHigh,
        modifier = Modifier.semantics {
            role = Role.RadioButton
            this.selected = selected
        },
    ) {
        Icon(field.icon, contentDescription = null, tint = if (selected) content else colors.onSurfaceVariant)
        Text(
            text = field.label,
            style = if (selected) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleMedium,
            color = content,
            modifier = Modifier.weight(1f),
        )
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            androidx.compose.animation.AnimatedVisibility(
                visible = selected,
                enter = fadeIn(motion.effects()) + scaleIn(motion.fastSpatial(), initialScale = 0.6f),
                exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.6f),
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = content)
            }
        }
    }
}

private val PlaylistSortField.icon: ImageVector
    get() = when (this) {
        PlaylistSortField.PLAYLIST_ORDER -> Icons.Rounded.FormatListNumbered
        PlaylistSortField.TITLE -> Icons.Rounded.SortByAlpha
        PlaylistSortField.ARTIST -> Icons.Rounded.Person
        PlaylistSortField.ALBUM -> Icons.Rounded.Album
        PlaylistSortField.DURATION -> Icons.Rounded.Schedule
    }

private val SortDirections = listOf(false, true)
private val SortButtonPadding = PaddingValues(horizontal = 12.dp)

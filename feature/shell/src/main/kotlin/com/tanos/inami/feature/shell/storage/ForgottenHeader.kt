package com.tanos.inami.feature.shell.storage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.ForgottenQuery
import com.tanos.inami.model.ForgottenSort
import com.tanos.inami.model.ForgottenWindow

/** How much space unplayed songs take, how long counts as unplayed, and what the list shows. */
@Composable
internal fun ForgottenHeader(
    state: ForgottenUiState,
    canFilterDownloads: Boolean,
    onWindow: (ForgottenWindow) -> Unit,
    onSort: (ForgottenSort) -> Unit,
    onIncludePlaylists: (Boolean) -> Unit,
    onOnlyDownloaded: (Boolean) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ForgottenHero(state)
        SegmentedListHeader(stringResource(R.string.storage_not_played_for))
        InamiConnectedChoiceGroup(
            options = ForgottenWindow.entries,
            selected = state.query.window,
            onSelect = onWindow,
            label = { it.label },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SortMenu(state.query.sort, onSort)
            FilterMenu(state.query, canFilterDownloads, onIncludePlaylists, onOnlyDownloaded)
            Spacer(Modifier.weight(1f))
            SelectAllButton(state, onSelectAll, onClearSelection)
        }
    }
}

@Composable
private fun ForgottenHero(state: ForgottenUiState) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val result = state.result
    Surface(
        shape = cardShape(32.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (result == null) stringResource(R.string.storage_forgotten_tracks) else formatBytes(context, result.totalBytes),
                    style = if (result == null) {
                        MaterialTheme.typography.headlineSmallEmphasized
                    } else {
                        MaterialTheme.typography.displaySmallEmphasized.tabularFigures()
                    },
                )
                Text(
                    if (result == null) {
                        stringResource(R.string.storage_songs_with_no_plays_streams_scrobbles_or, state.query.window.label)
                    } else {
                        pluralStringResource(R.plurals.storage_in_songs_you_dont_play, result.tracks.size, result.tracks.size)
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (state.loading && result != null) LoadingIndicator(Modifier.size(48.dp), color = colors.onPrimaryContainer)
        }
    }
}

@Composable
private fun SortMenu(sort: ForgottenSort, onSort: (ForgottenSort) -> Unit) {
    val haptic = LocalHapticController.current
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = {
                haptic.quickClick()
                open = true
            },
            shapes = ButtonDefaults.shapes(),
            contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight),
        ) {
            Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(ButtonDefaults.IconSize))
            Text(sort.label())
        }
        InamiDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ForgottenSort.entries.forEach { option ->
                InamiDropdownMenuItem(
                    text = option.label(),
                    selected = option == sort,
                    onClick = {
                        haptic.quickClick()
                        open = false
                        onSort(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun FilterMenu(
    query: ForgottenQuery,
    canFilterDownloads: Boolean,
    onIncludePlaylists: (Boolean) -> Unit,
    onOnlyDownloaded: (Boolean) -> Unit,
) {
    val haptic = LocalHapticController.current
    var open by remember { mutableStateOf(false) }
    val active = listOf(query.includePlaylistTracks, query.onlyDownloadedByInami && canFilterDownloads).count { it }
    val label = if (active == 0) stringResource(R.string.storage_filters) else stringResource(R.string.storage_filters_active, active)
    val icon: @Composable () -> Unit = {
        Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(ButtonDefaults.IconSize))
    }
    val show = {
        haptic.quickClick()
        open = true
    }
    val padding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight)
    Box {
        if (active > 0) {
            FilledTonalButton(onClick = show, shapes = ButtonDefaults.shapes(), contentPadding = padding) { icon(); Text(label) }
        } else {
            OutlinedButton(onClick = show, shapes = ButtonDefaults.shapes(), contentPadding = padding) { icon(); Text(label) }
        }
        InamiDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            FilterItem(stringResource(R.string.storage_playlist_songs), query.includePlaylistTracks, onIncludePlaylists)
            if (canFilterDownloads) {
                FilterItem(stringResource(R.string.storage_only_inami_downloads), query.onlyDownloadedByInami, onOnlyDownloaded)
            }
        }
    }
}

@Composable
private fun FilterItem(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val haptic = LocalHapticController.current
    InamiDropdownMenuItem(
        text = label,
        selected = on,
        onClick = {
            haptic.toggleSwitch()
            onChange(!on)
        },
        trailingIcon = if (on) {
            { Icon(Icons.Rounded.Check, contentDescription = null) }
        } else {
            null
        },
    )
}

@Composable
private fun SelectAllButton(state: ForgottenUiState, onSelectAll: () -> Unit, onClearSelection: () -> Unit) {
    val haptic = LocalHapticController.current
    val tracks = state.result?.tracks.orEmpty()
    if (tracks.isEmpty()) return
    val allSelected = state.selected.size == tracks.size
    TextButton(
        onClick = {
            haptic.quickClick()
            if (allSelected) onClearSelection() else onSelectAll()
        },
        shapes = ButtonDefaults.shapes(),
    ) { Text(stringResource(if (allSelected) R.string.storage_none else R.string.storage_all)) }
}

private fun ForgottenSort.label(): String = when (this) {
    ForgottenSort.LARGEST -> "Largest first"
    ForgottenSort.OLDEST -> "Longest ago"
    ForgottenSort.NAME -> "A–Z"
}

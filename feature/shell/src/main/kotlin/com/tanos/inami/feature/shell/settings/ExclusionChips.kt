package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import kotlinx.coroutines.flow.StateFlow

private enum class ExclusionKind(val title: String, val addLabel: String, val emptyLabel: String, val icon: ImageVector) {
    ARTISTS("Artists", "Add artist", "No artists left out", Icons.Rounded.Person),
    GENRES("Genres", "Add genre", "No genres left out", Icons.Rounded.MusicNote),
}

interface ExclusionSource {
    val artistSuggestions: StateFlow<List<String>>
    val genreSuggestions: StateFlow<List<String>>

    fun addExclusion(artist: Boolean, value: String)

    fun removeExclusion(artist: Boolean, value: String)
}

@Composable
internal fun AutoPlaylistExclusions(artists: Set<String>, genres: Set<String>, viewModel: ExclusionSource) {
    ExclusionChips(
        title = stringResource(R.string.settings_leave_out),
        description = stringResource(R.string.settings_never_in_auto_playlists),
        artists = artists,
        genres = genres,
        source = viewModel,
    )
}

/**
 * Artists and genres to leave out: one connected row per list with a tonal add button, and the picks as 8dp input
 * chips under it. The square chips sit against the row's 28dp outer corners on purpose; tapping a chip removes it.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ExclusionChips(
    title: String,
    description: String,
    artists: Set<String>,
    genres: Set<String>,
    source: ExclusionSource,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    var picking by remember { mutableStateOf<ExclusionKind?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
        Column(
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = SegmentedListDefaults.SectionSpacing, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ExclusionKind.entries.forEachIndexed { index, kind ->
            val values = if (kind == ExclusionKind.ARTISTS) artists else genres
            val sorted = remember(values) { values.sortedBy { it.lowercase() } }
            SegmentedListItem(
                index = index,
                count = ExclusionKind.entries.size,
                contentPadding = PaddingValues(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f).animateContentSize(motion.spatial()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest, badgeShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                kind.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(kind.title, style = MaterialTheme.typography.titleMedium)
                            SupportingLine(if (values.isEmpty()) kind.emptyLabel else stringResource(R.string.settings_left_out, values.size))
                        }
                        FilledTonalIconButton(
                            onClick = {
                                haptic.sectionOpen()
                                picking = kind
                            },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = kind.addLabel)
                        }
                    }
                    if (sorted.isNotEmpty()) {
                        FlowRow(
                            modifier = Modifier.padding(start = 54.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            sorted.forEach { value ->
                                InputChip(
                                    selected = false,
                                    onClick = {
                                        haptic.quickClick()
                                        source.removeExclusion(kind == ExclusionKind.ARTISTS, value)
                                    },
                                    label = { Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.settings_stop_leaving_out, value),
                                            modifier = Modifier.size(InputChipDefaults.IconSize),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    picking?.let { kind ->
        ExclusionPickerSheet(
            kind = kind,
            excluded = if (kind == ExclusionKind.ARTISTS) artists else genres,
            viewModel = source,
            onDismiss = { picking = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExclusionPickerSheet(
    kind: ExclusionKind,
    excluded: Set<String>,
    viewModel: ExclusionSource,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val artists = kind == ExclusionKind.ARTISTS
    val suggestions by (if (artists) viewModel.artistSuggestions else viewModel.genreSuggestions).collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    val excludedKeys = remember(excluded) { excluded.mapTo(HashSet()) { it.lowercase() } }
    val shown = remember(suggestions, query, excludedKeys) {
        val needle = query.trim().lowercase()
        suggestions.asSequence()
            .filter { it.lowercase() !in excludedKeys && (needle.isEmpty() || needle in it.lowercase()) }
            .take(MAX_EXCLUSION_SUGGESTIONS)
            .toList()
    }
    val typed = query.trim()
    val canAddTyped = typed.isNotEmpty() && typed.lowercase() !in excludedKeys && shown.none { it.equals(typed, ignoreCase = true) }
    fun pick(value: String) {
        haptic.successPulse()
        viewModel.addExclusion(artists, value)
        onDismiss()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(kind.addLabel, style = MaterialTheme.typography.headlineSmallEmphasized)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text(if (artists) stringResource(R.string.settings_type_an_artist) else stringResource(R.string.settings_type_a_genre)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (canAddTyped) pick(typed) }),
                shape = cardShapes.extraLarge,
                modifier = Modifier.fillMaxWidth(),
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
            ) {
                val rows = (if (canAddTyped) listOf(typed) else emptyList()) + shown
                if (rows.isEmpty()) {
                    item(key = "empty") {
                        SupportingLine(
                            if (suggestions.isEmpty()) stringResource(R.string.settings_nothing_in_your_library_yet_type_a) else stringResource(R.string.settings_no_match_keep_typing),
                        )
                    }
                }
                itemsIndexed(rows, key = { index, value -> if (index == 0 && canAddTyped) "typed" else value }) { index, value ->
                    SegmentedListItem(
                        index = index,
                        count = rows.size,
                        onClick = { pick(value) },
                        modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                    ) {
                        Icon(
                            if (index == 0 && canAddTyped) Icons.Rounded.Add else if (artists) Icons.Rounded.Person else Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            if (index == 0 && canAddTyped) stringResource(R.string.settings_leave_out_2, value) else value,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

private const val MAX_EXCLUSION_SUGGESTIONS = 60

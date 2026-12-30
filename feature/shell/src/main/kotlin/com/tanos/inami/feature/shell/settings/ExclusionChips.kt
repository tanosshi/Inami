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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.HeroButton
import com.tanos.inami.designsystem.component.InamiCheckRow
import com.tanos.inami.designsystem.component.InamiRowIcon
import com.tanos.inami.designsystem.component.InamiSearchField
import com.tanos.inami.designsystem.component.InamiSheet
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.feature.shell.R
import kotlinx.coroutines.flow.StateFlow

private enum class ExclusionKind(val title: String, val addLabel: String, val emptyLabel: String, val icon: ImageVector) {
    ARTISTS("Artists", "Add artist", "No artists left out", Icons.Rounded.Person),
    GENRES("Genres", "Add genre", "No genres left out", Icons.Rounded.MusicNote),
}

interface ExclusionSource {
    val artistSuggestions: StateFlow<List<String>>
    val genreSuggestions: StateFlow<List<String>>

    fun addExclusions(artist: Boolean, values: List<String>)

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
    var query by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val rows = remember(suggestions, query, excluded, picked) { exclusionRows(suggestions, query, excluded, picked) }
    InamiSheet(
        title = stringResource(if (artists) R.string.settings_leave_out_artists else R.string.settings_leave_out_genres),
        onDismiss = onDismiss,
        scrollable = false,
        modifier = Modifier.imePadding(),
    ) {
        InamiSearchField(
            query = query,
            onQueryChange = { query = it },
            placeholder = stringResource(if (artists) R.string.settings_find_an_artist else R.string.settings_find_a_genre),
        )
        if (rows.isEmpty()) {
            SupportingLine(
                stringResource(if (suggestions.isEmpty()) R.string.settings_nothing_in_your_library_yet_type_a else R.string.settings_no_match_keep_typing),
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
        ) {
            itemsIndexed(rows, key = { _, row -> if (row.typed) "typed" else "name-${row.name}" }) { index, row ->
                InamiCheckRow(
                    index = index,
                    count = rows.size,
                    title = row.name,
                    detail = if (row.typed) stringResource(R.string.settings_not_in_your_library) else null,
                    checked = row.name in picked,
                    onCheckedChange = { on -> picked = if (on) picked + row.name else picked - row.name },
                    modifier = Modifier.animateItem(
                        fadeInSpec = InamiMotion.current.effects(),
                        placementSpec = InamiMotion.current.spatial(),
                        fadeOutSpec = InamiMotion.current.effects(),
                    ),
                    leading = { InamiRowIcon(kind.icon) },
                )
            }
        }
        HeroButton(
            label = if (picked.isEmpty()) stringResource(R.string.settings_leave_out) else stringResource(R.string.settings_leave_out_count, picked.size),
            primary = true,
            enabled = picked.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            haptic.successPulse()
            viewModel.addExclusions(artists, picked)
            onDismiss()
        }
    }
}

internal data class ExclusionRow(val name: String, val typed: Boolean)

/** Ticked names stay on top whatever is searched for, so nothing is left out unseen. */
internal fun exclusionRows(suggestions: List<String>, query: String, excluded: Set<String>, picked: List<String>): List<ExclusionRow> {
    val needle = query.trim()
    val taken = (excluded + picked).mapTo(HashSet()) { it.lowercase() }
    val known = suggestions.mapTo(HashSet()) { it.lowercase() }
    val matches = suggestions.asSequence()
        .filter { it.lowercase() !in taken && (needle.isEmpty() || it.contains(needle, ignoreCase = true)) }
        .distinctBy { it.lowercase() }
        .take(MAX_EXCLUSION_SUGGESTIONS)
        .map { ExclusionRow(it, typed = false) }
        .toList()
    val typed = needle.takeIf { it.isNotEmpty() && it.lowercase() !in taken && it.lowercase() !in known }
    return listOfNotNull(typed?.let { ExclusionRow(it, typed = true) }) +
        picked.map { ExclusionRow(it, typed = false) } + matches
}

private const val MAX_EXCLUSION_SUGGESTIONS = 60

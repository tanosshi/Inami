package com.tanos.inami.feature.shell.settings

import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.DuplicateKeepPreference
import com.tanos.inami.model.DuplicateRules
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DuplicateRulesSettings(
    rules: DuplicateRules,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    val hidden by viewModel.hiddenDuplicateCount.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(
            targetState = hidden,
            transitionSpec = InamiMotion.current.crossfade(),
            label = "hiddenDuplicates",
            modifier = Modifier.weight(1f),
        ) { count ->
            Text(
                text = when (count) {
                    0 -> stringResource(R.string.settings_no_duplicates_hidden_right_now)
                    1 -> stringResource(R.string.settings_1_duplicate_hidden_nothing_is_deleted)
                    else -> stringResource(R.string.settings_duplicates_hidden_nothing_is_deleted, count)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = {
                haptic.quickClick()
                viewModel.recheckDuplicates()
            },
            shapes = ButtonDefaults.shapes(),
        ) { Text(stringResource(R.string.shell_check_again)) }
    }
    SwitchRow(
        title = stringResource(R.string.settings_match_similar_titles),
        subtitle = stringResource(R.string.settings_remasters_of_the_same_length_count_as),
        checked = rules.matchSimilarTitles,
        onCheckedChange = { viewModel.setDuplicateRules(rules.copy(matchSimilarTitles = it)) },
    )
    DurationToleranceSlider(
        valueMs = rules.durationToleranceMs,
        onCommit = { viewModel.setDuplicateRules(rules.copy(durationToleranceMs = it)) },
    )
    SwitchRow(
        title = stringResource(R.string.settings_merge_artist_spellings),
        subtitle = stringResource(R.string.settings_treat_different_spellings_as_one_artist),
        checked = rules.mergeArtists,
        onCheckedChange = { viewModel.setDuplicateRules(rules.copy(mergeArtists = it)) },
    )
    SettingsExplainer(
        stringResource(R.string.settings_abc_and_abc_or_artist_feat_x),
    )
    Column(
        Modifier
            .settingsRole(SettingsItemRole.CARD_FILL)
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.settings_keep_the_copy_with), style = MaterialTheme.typography.bodyLarge)
        InamiConnectedChoiceGroup(
            options = DuplicateKeepPreference.entries,
            selected = rules.keep,
            onSelect = { viewModel.setDuplicateRules(rules.copy(keep = it)) },
            label = { it.label },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            rules.keep.description + stringResource(R.string.settings_on_a_tie_the_title_with_brackets),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DurationToleranceSlider(valueMs: Int, onCommit: (Int) -> Unit) {
    val haptic = LocalHapticController.current
    val range = DuplicateRules.DurationToleranceRangeMs
    var dragging by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(valueMs) { dragging = null }
    val shown = (dragging ?: valueMs).coerceIn(range)
    val label = String.format(Locale.getDefault(), "%.1f s", shown / 1_000f)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_length_difference), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Text(
            stringResource(R.string.settings_larger_gaps_count_as_separate_versions),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = shown.toFloat(),
            onValueChange = {
                val step = ((it / STEP_MS).roundToInt() * STEP_MS).coerceIn(range)
                if (step != shown) {
                    haptic.infiniteScrollTick()
                    dragging = step
                }
            },
            onValueChangeFinished = { dragging?.let(onCommit) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            modifier = Modifier.semantics {
                contentDescription = "Length difference"
                stateDescription = label
            },
        )
    }
}

private const val STEP_MS = 250

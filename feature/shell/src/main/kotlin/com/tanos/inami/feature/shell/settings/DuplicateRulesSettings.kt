package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "hiddenDuplicates",
            modifier = Modifier.weight(1f),
        ) { count ->
            Text(
                text = when (count) {
                    0 -> "No duplicates hidden right now"
                    1 -> "1 duplicate hidden. Nothing is deleted."
                    else -> "$count duplicates hidden. Nothing is deleted."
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
        ) { Text("Check again") }
    }
    SwitchRow(
        title = "Match similar titles",
        subtitle = "Remasters of the same length count as one",
        checked = rules.matchSimilarTitles,
        onCheckedChange = { viewModel.setDuplicateRules(rules.copy(matchSimilarTitles = it)) },
    )
    DurationToleranceSlider(
        valueMs = rules.durationToleranceMs,
        onCommit = { viewModel.setDuplicateRules(rules.copy(durationToleranceMs = it)) },
    )
    SwitchRow(
        title = "Merge artist spellings",
        subtitle = "Treat different spellings as one artist",
        checked = rules.mergeArtists,
        onCheckedChange = { viewModel.setDuplicateRules(rules.copy(mergeArtists = it)) },
    )
    SettingsExplainer(
        "\"Song (Remastered)\", \"Song - 2024 Remaster\" and \"Song\" count as one when their lengths match. " +
            "\"abc\" and \"ABC\", or \"Artist (feat. X)\" and \"Artist as X\", show as one artist; the one with the most songs stays.",
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Keep the copy with", style = MaterialTheme.typography.bodyLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            DuplicateKeepPreference.entries.forEachIndexed { index, preference ->
                SegmentedButton(
                    selected = rules.keep == preference,
                    onClick = {
                        haptic.toggleSwitch()
                        viewModel.setDuplicateRules(rules.copy(keep = preference))
                    },
                    shape = SegmentedButtonDefaults.itemShape(index, DuplicateKeepPreference.entries.size),
                    label = { Text(preference.label) },
                )
            }
        }
        Text(
            rules.keep.description + ". On a tie, the title with brackets wins.",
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
            Text("Length difference", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Text(
            "Larger gaps count as separate versions",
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

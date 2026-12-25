package com.tanos.inami.feature.shell.settings.songinfo

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.health.SheetButtons
import com.tanos.inami.feature.shell.health.SheetHeader
import com.tanos.inami.model.CustomProviderCategory

/** The other ways to enrich: some kinds only, or every song once more. */
@Composable
internal fun EnrichSheet(viewModel: SongInfoViewModel) {
    val state by viewModel.enrichSheet.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    ClosingSheet(state = state, onDismiss = viewModel::closeEnrichSheet) { shown ->
        RevealColumn(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            spacing = 20.dp,
        ) {
            SheetHeader(icon = Icons.Rounded.AutoAwesome, title = stringResource(R.string.settings_what_should_be_enriched), body = shown.explanation())
            InamiConnectedChoiceGroup(
                options = EnrichChoice.entries,
                selected = shown.choice,
                onSelect = viewModel::setEnrichChoice,
                label = EnrichChoice::label,
                modifier = Modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            )
            AnimatedVisibility(
                visible = shown.choice == EnrichChoice.KINDS,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
                exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    KindList(shown.kinds) {
                        haptic.toggleSwitch()
                        viewModel.toggleKind(it)
                    }
                    AgainSwitch(shown.again) {
                        haptic.toggleSwitch()
                        viewModel.setAgain(it)
                    }
                }
            }
        }
        val target = shown.target
        SheetButtons(
            confirm = when {
                shown.choice == EnrichChoice.KINDS && shown.kinds.none { it.picked } -> stringResource(R.string.settings_tick_a_kind)
                target == null -> stringResource(R.string.settings_enrich)
                target == 0 -> stringResource(R.string.settings_nothing_missing)
                else -> stringResource(R.string.settings_enrich_2, songs(target))
            },
            decline = stringResource(R.string.shell_not_now),
            enabled = (target ?: 0) > 0,
            busy = false,
            onConfirm = {
                haptic.successPulse()
                viewModel.startFromSheet()
            },
            onDecline = {
                haptic.quickClick()
                viewModel.closeEnrichSheet()
            },
        )
    }
}

private fun EnrichSheetState.explanation(): String = when (choice) {
    EnrichChoice.MISSING -> "Fills in missing ${kinds.map { it.kind }.inWords()}. What is there stays as it is."
    EnrichChoice.KINDS -> "Only what you tick. The rest stays as it is."
    EnrichChoice.EVERYTHING -> "Looks up ${if (songs == 1) "your song" else "all ${songs(songs)}"} again. Your own edits stay."
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun KindList(kinds: List<KindChoice>, onToggle: (CustomProviderCategory) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        kinds.forEachIndexed { index, choice ->
            SegmentedListItem(
                checked = choice.picked,
                onCheckedChange = { onToggle(choice.kind) },
                shapes = ListItemDefaults.segmentedShapes(index = index, count = kinds.size),
                colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                leadingContent = { Checkbox(checked = choice.picked, onCheckedChange = null) },
                supportingContent = { Text(if (choice.missing == 0) stringResource(R.string.settings_nothing_missing) else stringResource(R.string.settings_missing_in, songs(choice.missing))) },
            ) { Text(choice.kind.title) }
        }
    }
}

@Composable
private fun AgainSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShapes.large)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_also_songs_that_have_them), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.settings_looks_them_up_again_your_own_edits),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        InamiSwitch(checked = checked, onCheckedChange = null)
    }
}

/** Asked once after sources were chosen or automatic enriching was turned on: only new songs start by themselves. */
@Composable
internal fun WholeLibraryQuestion(viewModel: SongInfoViewModel) {
    val question by viewModel.question.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    ClosingSheet(state = question, onDismiss = { viewModel.answerQuestion(false) }) { missing ->
        SheetHeader(
            icon = Icons.Rounded.AutoAwesome,
            title = stringResource(R.string.settings_enrich_your_whole_library_now),
            body = stringResource(R.string.settings_something_missing_this_runs_in_the, songs(missing), if (missing == 1) "has" else "have"),
        )
        SheetButtons(
            confirm = stringResource(R.string.settings_enrich_2, songs(missing)),
            decline = stringResource(R.string.shell_not_now),
            enabled = true,
            busy = false,
            onConfirm = {
                haptic.successPulse()
                viewModel.answerQuestion(true)
            },
            onDecline = {
                haptic.quickClick()
                viewModel.answerQuestion(false)
            },
        )
    }
}

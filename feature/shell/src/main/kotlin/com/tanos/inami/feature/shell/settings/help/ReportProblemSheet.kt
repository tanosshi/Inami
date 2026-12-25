package com.tanos.inami.feature.shell.settings.help

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.health.SheetHeader
import com.tanos.inami.feature.shell.settings.songinfo.ClosingSheet
import com.tanos.inami.feature.shell.settings.songinfo.grouped

/** Collects a report, shows all of it, and only then hands it over. Nothing leaves the phone from here by itself. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReportProblemSheet(viewModel: ReportProblemViewModel) {
    val report by viewModel.report.collectAsStateWithLifecycle()
    val description by viewModel.description.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    ClosingSheet(state = report, onDismiss = viewModel::close) { state ->
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SheetHeader(
                icon = Icons.Rounded.BugReport,
                title = stringResource(R.string.settings_report_a_problem),
                body = stringResource(R.string.settings_nothing_is_sent_by_itself_look_at),
            )
            OutlinedTextField(
                value = description,
                onValueChange = viewModel::describe,
                label = { Text(stringResource(R.string.settings_what_went_wrong)) },
                supportingText = { Text(stringResource(R.string.settings_what_you_did_and_what_happened_instead)) },
                shape = cardShapes.large,
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
            )
            val parts = state.parts
            if (parts == null) {
                Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
            } else {
                Contents(state, parts, viewModel)
            }
        }
        state.problem?.let { problem ->
            Text(
                problem,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Text(
            stringResource(R.string.settings_issues_on_github_are_public_inami_copies),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val height = ButtonDefaults.MediumContainerHeight
            val ready = state.parts != null && !state.busy
            FilledTonalButton(
                onClick = {
                    haptic.quickClick()
                    viewModel.share()
                },
                enabled = ready,
                modifier = Modifier.weight(1f).height(height),
                shapes = buttonShapesFor(height),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                if (state.busy) LoadingIndicator(Modifier.size(32.dp)) else Text(stringResource(R.string.settings_share_file), style = MaterialTheme.typography.titleMedium, maxLines = 1)
            }
            Button(
                onClick = {
                    haptic.quickClick()
                    viewModel.openGitHub()
                },
                enabled = ready,
                modifier = Modifier.weight(1f).height(height),
                shapes = buttonShapesFor(height),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) { Text(stringResource(R.string.settings_open_github), style = MaterialTheme.typography.titleMedium, maxLines = 1) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Contents(state: ReportState, parts: ReportParts, viewModel: ReportProblemViewModel) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    var open by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        PartRow(
            index = 0,
            title = stringResource(R.string.settings_crash_reports),
            detail = when (val count = parts.crashes.size) {
                0 -> stringResource(R.string.settings_no_crash_was_recorded)
                1 -> stringResource(R.string.settings_the_latest_one)
                else -> stringResource(R.string.settings_the_latest, count)
            },
            checked = state.withCrashes,
            enabled = parts.crashes.isNotEmpty(),
            onChange = viewModel::includeCrashes,
        )
        PartRow(
            index = 1,
            title = stringResource(R.string.settings_app_log),
            detail = if (parts.log.isEmpty()) stringResource(R.string.settings_android_didnt_hand_it_over) else stringResource(R.string.settings_lines_from_this_session, parts.log.size.grouped()),
            checked = state.withLog,
            enabled = parts.log.isNotEmpty(),
            onChange = viewModel::includeLog,
        )
    }
    RevealColumn(spacing = 8.dp) {
        TextButton(
            onClick = {
                haptic.quickClick()
                open = !open
            },
            shapes = ButtonDefaults.shapes(),
        ) { Text(if (open) stringResource(R.string.settings_hide_the_report) else stringResource(R.string.settings_look_at_the_report)) }
        AnimatedVisibility(
            visible = open,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
            exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PreviewHeight)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, cardShapes.large)
                    .horizontalScroll(rememberScrollState()),
                contentPadding = PaddingValues(16.dp),
            ) {
                items(state.preview) { line ->
                    Text(
                        line,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        softWrap = false,
                        maxLines = 1,
                    )
                }
            }
        }
        Text(
            stringResource(R.string.settings_sign_ins_account_names_links_and_e),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PartRow(index: Int, title: String, detail: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val haptic = LocalHapticController.current
    SegmentedListItem(
        checked = checked,
        onCheckedChange = {
            haptic.toggleSwitch()
            onChange(it)
        },
        enabled = enabled,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = 2),
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        leadingContent = { Checkbox(checked = checked, onCheckedChange = null, enabled = enabled) },
        supportingContent = { Text(detail) },
    ) { Text(title) }
}

private val PreviewHeight = 240.dp

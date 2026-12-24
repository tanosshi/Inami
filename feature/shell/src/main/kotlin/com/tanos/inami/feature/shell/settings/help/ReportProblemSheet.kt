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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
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
                title = "Report a problem",
                body = "Nothing is sent by itself. Look at the report first, then decide where it goes.",
            )
            OutlinedTextField(
                value = description,
                onValueChange = viewModel::describe,
                label = { Text("What went wrong?") },
                supportingText = { Text("What you did, and what happened instead") },
                shape = MaterialTheme.shapes.large,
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
            "Issues on GitHub are public. Inami copies the report, so you can paste it there.",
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
                shapes = ButtonDefaults.shapesFor(height),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                if (state.busy) LoadingIndicator(Modifier.size(32.dp)) else Text("Share file", style = MaterialTheme.typography.titleMedium, maxLines = 1)
            }
            Button(
                onClick = {
                    haptic.quickClick()
                    viewModel.openGitHub()
                },
                enabled = ready,
                modifier = Modifier.weight(1f).height(height),
                shapes = ButtonDefaults.shapesFor(height),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) { Text("Open GitHub", style = MaterialTheme.typography.titleMedium, maxLines = 1) }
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
            title = "Crash reports",
            detail = when (val count = parts.crashes.size) {
                0 -> "No crash was recorded"
                1 -> "The latest one"
                else -> "The latest $count"
            },
            checked = state.withCrashes,
            enabled = parts.crashes.isNotEmpty(),
            onChange = viewModel::includeCrashes,
        )
        PartRow(
            index = 1,
            title = "App log",
            detail = if (parts.log.isEmpty()) "Android didn't hand it over" else "${parts.log.size.grouped()} lines from this session",
            checked = state.withLog,
            enabled = parts.log.isNotEmpty(),
            onChange = viewModel::includeLog,
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(
            onClick = {
                haptic.quickClick()
                open = !open
            },
            shapes = ButtonDefaults.shapes(),
        ) { Text(if (open) "Hide the report" else "Look at the report") }
        AnimatedVisibility(
            visible = open,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
            exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(PreviewHeight)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.large)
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
            "Sign-ins, account names, links and e-mail addresses are already taken out. Song names can be in it.",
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

package com.tanos.inami.diagnostics

import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShape
import java.io.File

@Composable
fun ProfiledDiagnosticsHost(modifier: Modifier = Modifier) {
    if (!ProfiledDiagnostics.available) return
    val open by ProfiledDiagnostics.screenOpen.collectAsStateWithLifecycle()
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = open,
        enter = fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.98f),
        exit = fadeOut(motion.fastEffects()),
    ) {
        Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            BackHandler(enabled = open) { ProfiledDiagnostics.closeScreen() }
            ProfiledDiagnosticsRoute(onClose = ProfiledDiagnostics::closeScreen)
        }
    }
}

@Composable
fun ProfiledDiagnosticsRoute(
    onClose: () -> Unit,
    viewModel: ProfiledDiagnosticsViewModel = viewModel(
        factory = viewModelFactory { initializer { ProfiledDiagnosticsViewModel() } },
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.resume()
        onPauseOrDispose { viewModel.pause() }
    }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var confirmNewSession by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.testing) "Testing log" else "Profiled diagnostics") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        DiagnosticsContent(
            state = state,
            contentPadding = padding,
            onStart = viewModel::start,
            onStop = viewModel::stop,
            onExport = viewModel::export,
            onVerbosity = viewModel::setVerbosity,
            onCategory = viewModel::setCategory,
            onBudget = viewModel::setBudget,
            onNewSession = { confirmNewSession = true },
            onClear = { confirmClear = true },
            onShare = { report -> shareArchive(context, report) },
            onDeleteBug = viewModel::deleteBug,
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Delete all diagnostic data?") },
            text = { Text("Every segment, crash snapshot and export for this install is deleted. This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        viewModel.clear()
                    },
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Keep") } },
        )
    }

    if (confirmNewSession) {
        AlertDialog(
            onDismissRequest = { confirmNewSession = false },
            title = { Text("Start a new session?") },
            text = { Text("The current session is finalised and stays available until you delete it. Collection continues in the new session.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmNewSession = false
                        viewModel.startNewSession()
                    },
                ) { Text("Start new") }
            },
            dismissButton = { TextButton(onClick = { confirmNewSession = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun DiagnosticsContent(
    state: ProfiledSnapshot,
    contentPadding: PaddingValues,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onExport: () -> Unit,
    onVerbosity: (DiagnosticVerbosity) -> Unit,
    onCategory: (DiagnosticCategory, Boolean) -> Unit,
    onBudget: (Long) -> Unit,
    onNewSession: () -> Unit,
    onClear: () -> Unit,
    onShare: (ExportReport) -> Unit,
    onDeleteBug: (Long) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { SessionHero(state, onStart, onStop, onExport, onNewSession, onClear) }
            if (state.crashLoopGuard) {
                item { WarningCard("Auto-resume paused", "Inami restarted three times without reaching the first frame. Start collection manually to keep gathering evidence.", "Resume collection", state.phase == ProfiledPhase.RECORDING, onStart) }
            }
            if (state.storageLow || state.diskLow) {
                item {
                    WarningCard(
                        title = if (state.diskLow) "Device storage is low" else "Diagnostic budget reached",
                        body = if (state.diskLow) {
                            "Less than 200 MB is free. Oldest segments are trimmed before critical evidence, but export soon."
                        } else {
                            "Collection has used ${formatBytes(state.storageBytes)} of ${formatBytes(state.budgetBytes)}. Oldest segments are removed first."
                        },
                        action = null,
                        actionBusy = false,
                        onAction = {},
                        container = MaterialTheme.colorScheme.tertiaryContainer,
                        content = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }
            state.collectorIssue?.let { issue ->
                item { WarningCard("Collector note", issue, null, false, {}) }
            }
            if (state.testing) item { MarkedBugs(state.bugs, onDeleteBug) }
            item { MetricsGrid(state) }
            item { ExportCard(state, onExport, onShare) }
            item { SamplingSection(state, onVerbosity, onCategory, onBudget) }
            item { QualityCard(state) }
            item { LifetimeNote() }
        }
    }
}

@Composable
private fun SessionHero(
    state: ProfiledSnapshot,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onExport: () -> Unit,
    onNewSession: () -> Unit,
    onClear: () -> Unit,
) {
    val motion = InamiMotion.current
    val statusColor by animateColorAsState(
        targetValue = when (state.phase) {
            ProfiledPhase.RECORDING -> MaterialTheme.colorScheme.tertiary
            ProfiledPhase.STOPPED -> MaterialTheme.colorScheme.secondary
            ProfiledPhase.NOT_STARTED -> MaterialTheme.colorScheme.outline
        },
        animationSpec = motion.effects(),
        label = "diagnosticStatus",
    )
    val statusText = when (state.phase) {
        ProfiledPhase.RECORDING -> "Recording"
        ProfiledPhase.STOPPED -> "Stopped, kept for export"
        ProfiledPhase.NOT_STARTED -> "Not collecting"
    }
    var menuOpen by remember { mutableStateOf(false) }
    val busy = state.export is ExportState.Running
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(motion.spatial())
            .semantics { stateDescription = "$statusText, ${formatDuration(state.durationMs)}" },
        shape = cardShape(topStart = 28.dp, topEnd = 28.dp, bottomEnd = 8.dp, bottomStart = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clipCircle(statusColor))
                Spacer(Modifier.size(8.dp))
                AnimatedContent(targetState = statusText, transitionSpec = motion.crossfade(), label = "status") { text ->
                    Text(
                        text,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menuOpen = true }, enabled = !busy) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More actions")
                    }
                    InamiDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        InamiDropdownMenuItem(
                            text = "Start new session",
                            leadingIcon = { Icon(Icons.Filled.RestartAlt, contentDescription = null) },
                            enabled = state.phase != ProfiledPhase.NOT_STARTED,
                            onClick = {
                                menuOpen = false
                                onNewSession()
                            },
                        )
                        InamiDropdownMenuItem(
                            text = "Delete diagnostic data",
                            destructive = true,
                            leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null) },
                            enabled = state.phase != ProfiledPhase.NOT_STARTED,
                            onClick = {
                                menuOpen = false
                                onClear()
                            },
                        )
                    }
                }
            }
            Text(
                text = formatDuration(state.durationMs),
                style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Medium).tabularFigures(),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = when (state.phase) {
                    ProfiledPhase.RECORDING -> "${state.eventCount} records, ${state.segments} segments, ${state.processRestarts} restarts"
                    ProfiledPhase.STOPPED if state.testing -> "Everything is kept. Recording starts again with the app."
                    ProfiledPhase.STOPPED -> "Session data is kept. Export it or start a new session."
                    ProfiledPhase.NOT_STARTED -> "Collects frames, CPU, memory, battery, playback, network, database and errors."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinearProgressIndicator(
                progress = { state.storageFraction },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = if (state.storageLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
            Text(
                text = "${formatBytes(state.storageBytes)} of ${formatBytes(state.budgetBytes)} used" +
                    if (state.testing) ", and up to 256 MB for pictures and the app log" else "",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.phase == ProfiledPhase.RECORDING) {
                    Button(onClick = onStop, enabled = !busy, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Stop")
                    }
                } else {
                    Button(onClick = onStart, enabled = !busy, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text(if (state.phase == ProfiledPhase.NOT_STARTED) "Start collecting" else "Start new session")
                    }
                }
                FilledTonalButton(
                    onClick = onExport,
                    enabled = state.phase != ProfiledPhase.NOT_STARTED && !busy,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Export")
                }
            }
        }
    }
}

@Composable
private fun MarkedBugs(bugs: List<BugMark>, onDelete: (Long) -> Unit) {
    val haptic = LocalHapticController.current
    SectionCard("Marked bugs") {
        if (bugs.isEmpty()) {
            Text(
                "None yet. When something goes wrong, tap the bug at the edge of the screen. Over a sheet or dialog, tap with three fingers.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        bugs.asReversed().forEach { bug ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(bug.note.ifBlank { bug.kind.label }, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${bug.kind.label}, ${DateUtils.formatDateTime(LocalContext.current, bug.id, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = {
                        haptic.quickClick()
                        onDelete(bug.id)
                    },
                ) { Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete this bug") }
            }
        }
    }
}

@Composable
private fun MetricsGrid(state: ProfiledSnapshot) {
    val tiles = listOf(
        "Records" to state.eventCount.toString(),
        "Segments" to state.segments.toString(),
        "Restarts" to state.processRestarts.toString(),
        "Crashes" to state.crashes.toString(),
        "Interruptions" to state.interruptions.toString(),
        "Dropped" to state.droppedEvents.toString(),
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { (label, value) ->
                    MetricTile(label, value, Modifier.weight(1f))
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = cardShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium).tabularFigures())
        }
    }
}

@Composable
private fun ExportCard(state: ProfiledSnapshot, onExport: () -> Unit, onShare: (ExportReport) -> Unit) {
    SectionCard("Archive") {
        when (val export = state.export) {
            ExportState.Idle -> Text(
                if (state.phase == ProfiledPhase.NOT_STARTED) {
                    "Start a session to build an archive."
                } else if (state.testing) {
                    "A ZIP that opens with START-HERE.md: your marked bugs, the app log, taps, songs and pictures of Inami. Song names and account names are in it. Passwords, sign-ins and full links are not."
                } else {
                    "A ZIP with manifest, environment, performance, battery, playback, network, system, error and analysis files."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            is ExportState.Running -> Row(verticalAlignment = Alignment.CenterVertically) {
                LoadingIndicator(modifier = Modifier.size(40.dp))
                Spacer(Modifier.size(14.dp))
                Column {
                    Text("Building archive", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Text(export.stage, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            is ExportState.Done -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = if (export.report.verified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        if (export.report.verified) "Archive verified" else "Archive built, checksum check failed",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                }
                Text(
                    "${File(export.report.file).name} · ${formatBytes(export.report.bytes)} · ${export.report.entries} files · ${export.report.rows} rows",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    export.report.file,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { onShare(export.report) }, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Share")
                    }
                    TextButton(onClick = onExport) { Text("Export again") }
                }
            }

            is ExportState.Failed -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.size(8.dp))
                    Text("Export failed", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                }
                Text(export.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onExport) { Text("Try again") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SamplingSection(
    state: ProfiledSnapshot,
    onVerbosity: (DiagnosticVerbosity) -> Unit,
    onCategory: (DiagnosticCategory, Boolean) -> Unit,
    onBudget: (Long) -> Unit,
) {
    SectionCard("Collection") {
        Text(
            "Level",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        InamiConnectedChoiceGroup(
            options = DiagnosticVerbosity.entries,
            selected = state.verbosity,
            onSelect = onVerbosity,
            label = { it.label },
        )
        Text(
            state.verbosity.description + ". " + state.sampling + ".",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Categories",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DiagnosticCategory.entries.forEach { category ->
                FilterChip(
                    selected = category in state.categories,
                    onClick = { onCategory(category, category !in state.categories) },
                    label = { Text(category.label) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Storage budget",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        InamiConnectedChoiceGroup(
            options = listOf(64L, 128L, 256L, 512L).map { it * 1024 * 1024 },
            selected = state.budgetBytes,
            onSelect = onBudget,
            label = { formatBytes(it) },
        )
        Text(
            "Oldest segments are deleted first when the budget is full. Crash evidence is kept in a separate folder.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun QualityCard(state: ProfiledSnapshot) {
    SectionCard("Data quality") {
        QualityRow("Repaired segments", state.repairedSegments.toString())
        QualityRow("Trimmed segments", state.trimmedSegments.toString())
        QualityRow("Emergency records", state.emergencyEvents.toString())
        QualityRow("Last interruption", state.lastInterruptionReason ?: "None")
        QualityRow("Written queue limit", "4,096 records, 1.5 s flush")
        QualityRow("Free device storage", if (state.freeDiskBytes > 0) formatBytes(state.freeDiskBytes) else "Unknown")
    }
}

@Composable
private fun QualityRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = cardShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 4.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium))
            content()
        }
    }
}

@Composable
private fun WarningCard(
    title: String,
    body: String,
    action: String?,
    actionBusy: Boolean,
    onAction: () -> Unit,
    container: Color = MaterialTheme.colorScheme.errorContainer,
    content: Color = MaterialTheme.colorScheme.onErrorContainer,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = cardShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 4.dp),
        color = container,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = content)
                Spacer(Modifier.size(8.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = content,
                )
            }
            Text(body, style = MaterialTheme.typography.bodyMedium, color = content)
            if (action != null) {
                TextButton(onClick = onAction, enabled = !actionBusy) {
                    Text(action, color = content)
                }
            }
        }
    }
}

@Composable
private fun LifetimeNote() {
    Text(
        "Collection runs only while Inami's process is alive. Android can stop it, and the next launch " +
            "reopens the same session and records the gap. No wake lock or foreground service is used.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

private fun Modifier.clipCircle(color: Color): Modifier =
    background(color, androidx.compose.foundation.shape.CircleShape)

private fun shareArchive(context: Context, report: ExportReport) {
    runCatching {
        val file = File(report.file)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.diagnostics", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share diagnostics"))
    }
}

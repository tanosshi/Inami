package com.tanos.inami.feature.shell.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConfirmDialog
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiSearchField
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.feature.shell.FullScreenOverlay
import com.tanos.inami.feature.shell.R
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The app's own log: what went wrong, when, and in which part. */
@Composable
fun LogViewerPage(onBack: () -> Unit, viewModel: LogViewerViewModel = hiltViewModel()) {
    val lines by viewModel.lines.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val crashReports by viewModel.crashReports.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    FullScreenOverlay(
        title = stringResource(R.string.logs_title),
        onBack = onBack,
        actions = { LogActions(onSave = viewModel::save, onRefresh = viewModel::refresh, onClear = { confirmClear = true }) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CrashReportsCard(
                reports = crashReports,
                onDelete = viewModel::deleteCrashReport,
                onClearAll = viewModel::clearCrashReports,
            )
            LogList(lines, loading, saved, Modifier.weight(1f))
        }
    }
    if (confirmClear) {
        InamiConfirmDialog(
            title = stringResource(R.string.logs_clear_the_log),
            text = stringResource(R.string.logs_everything_so_far_is_gone),
            confirmLabel = stringResource(R.string.settings_clear),
            onConfirm = {
                confirmClear = false
                viewModel.clear()
            },
            onDismiss = { confirmClear = false },
            icon = Icons.Rounded.Delete,
            destructive = true,
        )
    }
}

@Composable
private fun LogActions(onSave: (Uri) -> Unit, onRefresh: () -> Unit, onClear: () -> Unit) {
    val haptic = LocalHapticController.current
    var menuOpen by remember { mutableStateOf(false) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) onSave(uri)
    }
    val saveLabel = stringResource(R.string.settings_save_logs_to_file)
    val moreLabel = stringResource(R.string.logs_more)
    Row {
        InamiTooltip(saveLabel) {
            IconButton(onClick = { haptic.quickClick(); saver.launch("inami-logs.txt") }, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Save, contentDescription = saveLabel)
            }
        }
        Box {
            InamiTooltip(moreLabel) {
                IconButton(onClick = { haptic.quickClick(); menuOpen = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = moreLabel)
                }
            }
            InamiDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                InamiDropdownMenuItem(
                    text = stringResource(R.string.settings_refresh),
                    onClick = {
                        haptic.quickClick()
                        menuOpen = false
                        onRefresh()
                    },
                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                )
                InamiDropdownMenuItem(
                    text = stringResource(R.string.settings_clear),
                    onClick = {
                        haptic.quickClick()
                        menuOpen = false
                        onClear()
                    },
                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                    destructive = true,
                )
            }
        }
    }
}

private enum class TimeWindow(val label: String, val millis: Long?) {
    ALL("All", null),
    S30("30 s", 30_000L),
    M1("1 m", 60_000L),
    M5("5 m", 300_000L),
    M15("15 m", 900_000L),
}

@Composable
private fun LogList(lines: List<String>, loading: Boolean, saved: LogSave?, modifier: Modifier) {
    var words by rememberSaveable { mutableStateOf("") }
    var problemsOnly by rememberSaveable { mutableStateOf(false) }
    var window by rememberSaveable { mutableStateOf(TimeWindow.ALL) }
    // A log holds thousands of lines; reading and searching them on the main thread would stall typing.
    val parsed by produceState<List<LogLine>?>(null, lines) {
        value = withContext(Dispatchers.Default) {
            val calendar = Calendar.getInstance()
            lines.map { parseLogLine(it, calendar) }
        }
    }
    val matches by produceState(LogMatches(emptyList(), emptyList()), parsed, words, window) {
        val source = parsed ?: return@produceState
        value = withContext(Dispatchers.Default) {
            source.matching(words, window.millis?.let { System.currentTimeMillis() - it })
        }
    }
    val shown = if (problemsOnly) matches.problems else matches.all
    val listState = rememberLazyListState()
    LaunchedEffect(shown) { if (shown.isNotEmpty()) listState.scrollToItem(shown.lastIndex) }
    val everything = stringResource(R.string.logs_everything)
    val problems = stringResource(R.string.logs_problems, matches.problems.size)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        InamiSearchField(query = words, onQueryChange = { words = it }, placeholder = stringResource(R.string.logs_word_or_tag))
        InamiConnectedChoiceGroup(
            options = listOf(false, true),
            selected = problemsOnly,
            onSelect = { problemsOnly = it },
            label = { if (it) problems else everything },
            modifier = Modifier.fillMaxWidth(),
        )
        InamiConnectedChoiceGroup(
            options = TimeWindow.entries,
            selected = window,
            onSelect = { window = it },
            label = TimeWindow::label,
            maxPerLine = TimeWindow.entries.size,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = when (saved) {
                null -> stringResource(R.string.settings_lines, shown.size, lines.size)
                is LogSave.Done -> stringResource(R.string.settings_saved_lines_to_the_file_you_picked, saved.lines)
                LogSave.Failed -> stringResource(R.string.settings_the_file_couldnt_be_written_pick_another)
            },
            style = MaterialTheme.typography.labelMedium,
            color = if (saved == LogSave.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (loading) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        if (shown.isEmpty() && !loading && parsed != null) {
            InamiEmptyState(
                message = stringResource(if (problemsOnly) R.string.logs_no_problems else R.string.logs_nothing_here),
                hint = stringResource(R.string.logs_try_another_word_or_a_longer_time).takeIf { words.isNotBlank() || window != TimeWindow.ALL },
                icon = if (problemsOnly) Icons.Outlined.CheckCircle else Icons.Outlined.SearchOff,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        } else {
            SelectionContainer(Modifier.weight(1f)) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().scrollTopFade(listState),
                    state = listState,
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(shown) { LogEntry(it) }
                }
            }
        }
    }
}

@Composable
private fun LogEntry(line: LogLine) {
    val colors = MaterialTheme.colorScheme
    val edge = when (line.level) {
        'E', 'F' -> colors.error
        'W' -> colors.tertiary
        else -> colors.outlineVariant
    }
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind { drawRect(edge, size = Size(3.dp.toPx(), size.height)) }
            .padding(start = 12.dp),
    ) {
        if (line.tag.isNotEmpty()) {
            Text("${line.time} · ${line.tag}", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        }
        Text(line.message, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
    }
}

package com.tanos.inami.feature.shell.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.diagnostics.CrashReport
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import java.util.Calendar
import kotlinx.coroutines.launch

@Composable
fun LogViewerRoute(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: LogViewerViewModel = hiltViewModel(),
) {
    val lines by viewModel.lines.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val crashReports by viewModel.crashReports.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refresh() }
    LogViewerScreen(
        lines = lines,
        loading = loading,
        crashReports = crashReports,
        onDeleteCrashReport = viewModel::deleteCrashReport,
        onClearCrashReports = viewModel::clearCrashReports,
        onRefresh = viewModel::refresh,
        onClear = viewModel::clear,
        saved = saved,
        onSave = viewModel::save,
        modifier = modifier,
        contentPadding = contentPadding,
    )
}

private enum class TimeWindow(val label: String, val millis: Long) {
    ALL("All", 0L),
    S30("30s", 30_000L),
    M1("1m", 60_000L),
    M5("5m", 300_000L),
    M15("15m", 900_000L),
}

@Composable
fun LogViewerScreen(
    lines: List<String>,
    loading: Boolean,
    crashReports: List<CrashReport>,
    onDeleteCrashReport: (String) -> Unit,
    onClearCrashReports: () -> Unit,
    onRefresh: () -> Unit,
    onClear: () -> Unit,
    saved: LogSave?,
    onSave: (Uri) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val haptic = LocalHapticController.current
    var filter by rememberSaveable { mutableStateOf("") }
    var errorsOnly by rememberSaveable { mutableStateOf(false) }
    var window by rememberSaveable { mutableStateOf(TimeWindow.ALL) }
    val logSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) onSave(uri)
    }

    val filtered = remember(lines, filter, errorsOnly, window) {
        val cutoff = if (window == TimeWindow.ALL) 0L else System.currentTimeMillis() - window.millis
        lines.filter { line ->
            (filter.isBlank() || line.contains(filter, ignoreCase = true)) &&
                (!errorsOnly || isErrorOrWarn(line)) &&
                (cutoff == 0L || withinWindow(line, cutoff))
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(filtered.size) {
        if (filtered.isNotEmpty()) listState.scrollToItem(filtered.lastIndex)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 12.dp),
    ) {
        CrashReportsCard(
            reports = crashReports,
            onDelete = onDeleteCrashReport,
            onClearAll = onClearCrashReports,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        OutlinedTextField(
            value = filter,
            onValueChange = { filter = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.settings_filter_by_word_or_tag)) },
            trailingIcon = {
                if (filter.isNotEmpty()) {
                    InamiTooltip(stringResource(R.string.settings_clear_filter)) {
                        IconButton(onClick = { haptic.quickClick(); filter = "" }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.settings_clear_filter))
                        }
                    }
                }
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                shape = cardShapes.extraLargeIncreased,
                selected = errorsOnly,
                onClick = { haptic.quickClick(); errorsOnly = !errorsOnly },
                label = { Text(stringResource(R.string.settings_errors_only)) },
            )
            InamiTooltip(stringResource(R.string.settings_refresh)) {
                IconButton(onClick = { haptic.quickClick(); onRefresh() }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.settings_refresh))
                }
            }
            InamiTooltip(stringResource(R.string.settings_save_logs_to_file)) {
                IconButton(onClick = { haptic.quickClick(); logSaver.launch("inami-logs.txt") }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Save, contentDescription = stringResource(R.string.settings_save_logs_to_file))
                }
            }
            InamiTooltip(stringResource(R.string.settings_clear)) {
                IconButton(onClick = { haptic.quickClick(); onClear() }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.settings_clear))
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TimeWindow.entries.forEach { option ->
                FilterChip(
                    shape = cardShapes.extraLargeIncreased,
                    selected = window == option,
                    onClick = { haptic.quickClick(); window = option },
                    label = { Text(option.label) },
                )
            }
        }
        Text(
            text = when (saved) {
                null -> stringResource(R.string.settings_lines, filtered.size, lines.size)
                is LogSave.Done -> stringResource(R.string.settings_saved_lines_to_the_file_you_picked, saved.lines)
                LogSave.Failed -> stringResource(R.string.settings_the_file_couldnt_be_written_pick_another)
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (saved == LogSave.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (loading) {
            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f).scrollTopFade(listState),
            state = listState,
        ) {
            items(items = filtered) { line ->
                Text(
                    text = line,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    color = lineColor(line),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

private fun withinWindow(line: String, cutoffEpochMs: Long): Boolean {
    val epoch = parseLineEpoch(line) ?: return true
    return epoch >= cutoffEpochMs
}

private fun parseLineEpoch(line: String): Long? = runCatching {
    if (line.length < 18) return null
    val month = line.substring(0, 2).toInt()
    val day = line.substring(3, 5).toInt()
    val hour = line.substring(6, 8).toInt()
    val minute = line.substring(9, 11).toInt()
    val second = line.substring(12, 14).toInt()
    val millis = line.substring(15, 18).toInt()
    val calendar = Calendar.getInstance()
    calendar.set(Calendar.MONTH, month - 1)
    calendar.set(Calendar.DAY_OF_MONTH, day)
    calendar.set(Calendar.HOUR_OF_DAY, hour)
    calendar.set(Calendar.MINUTE, minute)
    calendar.set(Calendar.SECOND, second)
    calendar.set(Calendar.MILLISECOND, millis)
    calendar.timeInMillis
}.getOrNull()

private fun isErrorOrWarn(line: String): Boolean {
    val level = levelOf(line) ?: return false
    return level == 'E' || level == 'W' || level == 'F'
}

private fun levelOf(line: String): Char? {
    val slash = line.indexOf('/')
    if (slash <= 0) return null
    val candidate = line[slash - 1]
    return candidate.takeIf { it in "VDIWEF" }
}

@Composable
private fun lineColor(line: String): androidx.compose.ui.graphics.Color = when (levelOf(line)) {
    'E', 'F' -> MaterialTheme.colorScheme.error
    'W' -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.onSurface
}

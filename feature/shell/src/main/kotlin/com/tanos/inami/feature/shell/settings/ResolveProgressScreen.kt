package com.tanos.inami.feature.shell.settings

import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.util.keyedUniquely
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.ResolveItem
import com.tanos.inami.data.ResolveItemState
import com.tanos.inami.data.ResolveStatus
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.feature.shell.R
import java.text.DateFormat
import java.util.Date
import com.tanos.inami.designsystem.LocalHapticController

/** Live view of a "Resolve not found" run: per-song status plus the run log. */
@Composable
fun ResolveProgressScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ResolveProgressViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    val status by viewModel.status.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val newestLogs = remember(logs) { logs.keyedUniquely { "${it.timestampMillis}_${it.message.hashCode()}" }.asReversed() }
    var showLogs by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = stringResource(R.string.settings_resolving_songs), onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        Column(Modifier.padding(innerPadding).fillMaxSize()) {
            Text(
                text = when (val current = status) {
                    ResolveStatus.Idle -> stringResource(R.string.settings_no_resolve_run_yet)
                    is ResolveStatus.Running ->
                        stringResource(R.string.settings_resolving_of, current.done + 1, current.total) +
                            current.currentTitle.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
                    is ResolveStatus.Completed ->
                        stringResource(R.string.settings_finished_resolved_failed, current.resolved, current.failed)
                },
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
            val listState = rememberLazyListState()
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().scrollTopFade(listState),
                state = listState,
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(items, key = { it.id }) { item ->
                    ResolveItemRow(item = item, onRetry = { viewModel.retry(item.id) })
                }
                if (logs.isNotEmpty()) {
                    item {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        TextButton(
                            onClick = { haptic.quickClick(); showLogs = !showLogs },
                            modifier = Modifier.padding(horizontal = 8.dp),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(if (showLogs) stringResource(R.string.settings_hide_logs) else stringResource(R.string.settings_show_logs, logs.size))
                        }
                    }
                    if (showLogs) {
                        items(newestLogs, key = { it.key }) { (_, entry) ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
                                Text(
                                    text = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(entry.timestampMillis)),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                                Text(
                                    text = entry.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (entry.isError) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResolveItemRow(item: ResolveItem, onRetry: () -> Unit) {
    val haptic = LocalHapticController.current
    ListItem(
        headlineContent = { Text(item.displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            when (val state = item.state) {
                ResolveItemState.Pending -> Text(stringResource(R.string.settings_waiting))
                ResolveItemState.Searching -> Text(stringResource(R.string.settings_searching))
                ResolveItemState.AddedOnline -> Text(stringResource(R.string.settings_added_as_online_entry))
                ResolveItemState.Downloading -> Text(stringResource(R.string.settings_downloading_2))
                ResolveItemState.Downloaded -> Text(stringResource(R.string.settings_downloaded_to_library))
                is ResolveItemState.Failed -> Text(
                    state.reason,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        trailingContent = {
            when (item.state) {
                ResolveItemState.Searching, ResolveItemState.Downloading ->
                    LoadingIndicator(modifier = Modifier.size(20.dp))
                ResolveItemState.AddedOnline ->
                    Icon(Icons.Filled.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                ResolveItemState.Downloaded ->
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                is ResolveItemState.Failed -> Row {
                    Icon(
                        Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    TextButton(onClick = { haptic.quickClick(); onRetry() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_retry)) }
                }
                ResolveItemState.Pending -> Unit
            }
        },
    )
}

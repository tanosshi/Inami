package com.tanos.inami.feature.shell.settings

import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.util.keyedUniquely
import androidx.compose.material3.LinearWavyProgressIndicator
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
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.SkipNext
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
import com.tanos.inami.data.TranslationBatchItem
import com.tanos.inami.data.TranslationBatchStatus
import com.tanos.inami.data.TranslationItemState
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.feature.shell.R
import java.text.DateFormat
import java.util.Date
import com.tanos.inami.designsystem.LocalHapticController

/** Live view of a "save all translations" run: per-song status plus the run log. */
@Composable
fun TranslationProgressScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TranslationProgressViewModel = hiltViewModel(),
) {
    val haptic = LocalHapticController.current
    val status by viewModel.status.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val newestLogs = remember(logs) { logs.keyedUniquely { "${it.timestampMillis}_${it.message.hashCode()}" }.asReversed() }
    var showLogs by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = stringResource(R.string.settings_saving_translations), onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        Column(Modifier.padding(innerPadding).fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = when (val current = status) {
                        TranslationBatchStatus.Idle -> stringResource(R.string.settings_no_translation_run_yet)
                        is TranslationBatchStatus.Running -> if (current.total == 0) {
                            stringResource(R.string.settings_preparing_translations)
                        } else {
                            stringResource(R.string.settings_of_translated, current.done.coerceAtMost(current.total), current.total) +
                                current.currentTitle.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
                        }
                        is TranslationBatchStatus.Completed ->
                            stringResource(R.string.settings_finished_translated_skipped_failed, current.translated, current.skipped, current.failed)
                        TranslationBatchStatus.Stopped -> stringResource(R.string.settings_stopped)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                when (status) {
                    is TranslationBatchStatus.Running ->
                        TextButton(onClick = { haptic.quickClick(); viewModel.stop() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_stop)) }
                    TranslationBatchStatus.Stopped ->
                        TextButton(onClick = { haptic.quickClick(); viewModel.resume() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_resume)) }
                    else -> Unit
                }
            }
            (status as? TranslationBatchStatus.Running)?.let { running ->
                if (running.total > 0) {
                    LinearWavyProgressIndicator(
                        progress = { running.done.toFloat() / running.total },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    )
                }
            }
            val listState = rememberLazyListState()
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().scrollTopFade(listState),
                state = listState,
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(items, key = { it.songId }) { item ->
                    TranslationItemRow(item)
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
                                    text = DateFormat.getTimeInstance(DateFormat.SHORT)
                                        .format(Date(entry.timestampMillis)),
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
private fun TranslationItemRow(item: TranslationBatchItem) {
    ListItem(
        headlineContent = { Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            val text = when (item.state) {
                TranslationItemState.PENDING -> stringResource(R.string.settings_waiting)
                TranslationItemState.TRANSLATING -> stringResource(R.string.settings_translating)
                TranslationItemState.TRANSLATED -> item.detail?.let { stringResource(R.string.settings_translated_via, it) } ?: stringResource(R.string.settings_translated)
                TranslationItemState.SKIPPED -> item.detail ?: stringResource(R.string.settings_skipped)
                TranslationItemState.FAILED -> item.detail ?: stringResource(R.string.settings_failed)
                TranslationItemState.STOPPED -> stringResource(R.string.settings_stopped_2)
            }
            Text(
                text = if (item.artist.isBlank()) text else "${item.artist} — $text",
                color = if (item.state == TranslationItemState.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            when (item.state) {
                TranslationItemState.TRANSLATING ->
                    LoadingIndicator(modifier = Modifier.size(20.dp))
                TranslationItemState.TRANSLATED ->
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                TranslationItemState.SKIPPED ->
                    Icon(Icons.Filled.SkipNext, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                TranslationItemState.FAILED ->
                    Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                TranslationItemState.PENDING, TranslationItemState.STOPPED -> Unit
            }
        },
    )
}

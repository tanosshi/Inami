package com.tanos.inami.feature.shell.settings

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.TranslationBatchItem
import com.tanos.inami.data.TranslationBatchStatus
import com.tanos.inami.data.TranslationItemState
import com.tanos.inami.feature.shell.R

/** Live view of a "save all translations" run: per-song status plus the run log. */
@Composable
fun TranslationProgressScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TranslationProgressViewModel = hiltViewModel(),
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    BatchProgressPage(
        title = stringResource(R.string.settings_saving_translations),
        summary = remember(status, items, resources) { translationSummary(status, items, resources) },
        rows = remember(items, resources) { items.map { it.toRow(resources) } },
        logs = remember(logs) { logs.map { BatchLogLine(it.timestampMillis, it.message, it.isError) } },
        failedLabel = stringResource(R.string.settings_failed),
        doneLabel = stringResource(R.string.settings_translated),
        emptyMessage = stringResource(R.string.progress_nothing_translated_yet),
        emptyHint = stringResource(R.string.progress_start_saving_translations),
        onNavigateUp = onNavigateUp,
        modifier = modifier,
        onAction = { if (status is TranslationBatchStatus.Stopped) viewModel.resume() else viewModel.stop() },
    )
}

private fun translationSummary(
    status: TranslationBatchStatus,
    items: List<TranslationBatchItem>,
    resources: Resources,
): BatchSummary? = when (status) {
    TranslationBatchStatus.Idle -> null
    is TranslationBatchStatus.Running -> BatchSummary(
        number = status.done.coerceAtMost(status.total),
        caption = resources.getString(R.string.progress_of, status.total),
        detail = when {
            status.total == 0 -> resources.getString(R.string.settings_preparing_translations)
            status.currentTitle.isNotBlank() -> resources.getString(R.string.progress_now, status.currentTitle)
            else -> null
        },
        fraction = if (status.total == 0) null else status.done.toFloat() / status.total,
        running = true,
        action = resources.getString(R.string.settings_stop),
    )
    is TranslationBatchStatus.Completed -> BatchSummary(
        number = status.translated,
        caption = resources.getString(R.string.progress_translated),
        detail = resources.getString(R.string.progress_skipped_and_failed, status.skipped, status.failed),
        fraction = null,
        running = false,
    )
    TranslationBatchStatus.Stopped -> BatchSummary(
        number = items.count { it.state == TranslationItemState.TRANSLATED },
        caption = resources.getString(R.string.progress_translated),
        detail = resources.getString(R.string.progress_stopped_saved),
        fraction = null,
        running = false,
        action = resources.getString(R.string.settings_resume),
    )
}

private fun TranslationBatchItem.toRow(resources: Resources): BatchRow {
    val (rowState, text) = when (state) {
        TranslationItemState.PENDING -> BatchRowState.WAITING to resources.getString(R.string.settings_waiting)
        TranslationItemState.TRANSLATING -> BatchRowState.WORKING to resources.getString(R.string.settings_translating)
        TranslationItemState.TRANSLATED -> BatchRowState.DONE to
            (detail?.let { resources.getString(R.string.settings_translated_via, it) } ?: resources.getString(R.string.settings_translated))
        TranslationItemState.SKIPPED -> BatchRowState.SKIPPED to (detail ?: resources.getString(R.string.settings_skipped))
        TranslationItemState.FAILED -> BatchRowState.FAILED to (detail ?: resources.getString(R.string.settings_failed))
        TranslationItemState.STOPPED -> BatchRowState.NOT_REACHED to resources.getString(R.string.settings_stopped_2)
    }
    return BatchRow(songId, title, listOf(artist, text).filter(String::isNotBlank).joinToString(" · "), rowState)
}

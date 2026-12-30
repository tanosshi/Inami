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
import com.tanos.inami.data.ResolveItem
import com.tanos.inami.data.ResolveItemState
import com.tanos.inami.data.ResolveStatus
import com.tanos.inami.feature.shell.R

/** Live view of a search for a playlist's missing songs: what is found, what isn't, and the run log. */
@Composable
fun ResolveProgressScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ResolveProgressViewModel = hiltViewModel(),
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val running = status is ResolveStatus.Running
    BatchProgressPage(
        title = stringResource(R.string.progress_finding_songs),
        summary = remember(status, items, resources) { resolveSummary(status, items, resources) },
        rows = remember(items, resources) { items.map { it.toRow(resources) } },
        logs = remember(logs) { logs.map { BatchLogLine(it.timestampMillis, it.message, it.isError) } },
        failedLabel = stringResource(R.string.progress_not_found),
        doneLabel = stringResource(R.string.progress_found),
        emptyMessage = stringResource(R.string.progress_nothing_to_find),
        emptyHint = stringResource(R.string.progress_import_a_playlist_first),
        onNavigateUp = onNavigateUp,
        modifier = modifier,
        showCovers = true,
        onAction = viewModel::stop,
        onRetry = { viewModel.retry(it as Int) },
        onRetryAll = viewModel::retryUnresolved.takeUnless { running },
    )
}

private fun resolveSummary(status: ResolveStatus, items: List<ResolveItem>, resources: Resources): BatchSummary? = when (status) {
    ResolveStatus.Idle -> null
    is ResolveStatus.Running -> {
        val handled = items.count { it.state.isSettled }
        BatchSummary(
            number = handled,
            caption = resources.getString(R.string.progress_of, items.size),
            detail = status.currentTitle.takeIf(String::isNotBlank)?.let { resources.getString(R.string.progress_now, it) },
            fraction = if (items.isEmpty()) null else handled.toFloat() / items.size,
            running = true,
            action = resources.getString(if (status.stopping) R.string.progress_stopping else R.string.settings_stop),
            actionEnabled = !status.stopping,
        )
    }
    is ResolveStatus.Completed -> BatchSummary(
        number = status.resolved,
        caption = resources.getString(R.string.progress_of_found, items.size),
        detail = resources.getString(if (status.resolved == items.size) R.string.progress_every_song_found else R.string.progress_tap_to_pick_yourself),
        fraction = null,
        running = false,
    )
}

private val ResolveItemState.isSettled: Boolean
    get() = when (this) {
        ResolveItemState.AddedOnline, ResolveItemState.Downloaded, is ResolveItemState.Failed -> true
        ResolveItemState.Pending, ResolveItemState.Searching, ResolveItemState.Downloading, ResolveItemState.Stopped -> false
    }

private fun ResolveItem.toRow(resources: Resources): BatchRow {
    val (state, detail) = when (val current = state) {
        ResolveItemState.Pending -> BatchRowState.WAITING to resources.getString(R.string.settings_waiting)
        ResolveItemState.Searching -> BatchRowState.WORKING to resources.getString(R.string.settings_searching)
        ResolveItemState.Downloading -> BatchRowState.WORKING to resources.getString(R.string.settings_downloading_2)
        ResolveItemState.AddedOnline -> BatchRowState.ONLINE to resources.getString(R.string.progress_plays_online)
        ResolveItemState.Downloaded -> BatchRowState.DONE to resources.getString(R.string.progress_downloaded)
        ResolveItemState.Stopped -> BatchRowState.NOT_REACHED to resources.getString(R.string.progress_stopped_before)
        is ResolveItemState.Failed -> BatchRowState.FAILED to current.reason
    }
    return BatchRow(id, displayTitle, detail, state, artworkUrl)
}

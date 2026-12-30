package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiRowText
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.util.Keyed
import com.tanos.inami.designsystem.util.keyedUniquely
import com.tanos.inami.feature.shell.R
import java.text.DateFormat
import java.util.Date

/** Where one song of a long job stands. Sections appear in this order, so what needs the user comes first. */
internal enum class BatchRowState { FAILED, WORKING, NOT_REACHED, WAITING, DONE, ONLINE, SKIPPED }

internal data class BatchRow(
    val key: Any,
    val title: String,
    val detail: String,
    val state: BatchRowState,
    val artworkUrl: String? = null,
)

internal data class BatchLogLine(val timestampMillis: Long, val message: String, val isError: Boolean)

/** The block at the top: a big number, what it counts, and the one thing that can be done about it. */
internal data class BatchSummary(
    val number: Int,
    val caption: String,
    val detail: String?,
    val fraction: Float?,
    val running: Boolean,
    val action: String? = null,
    val actionEnabled: Boolean = true,
)

/** One page for every long job that goes through songs: how far it is, what failed, what is done, and its log. */
@Composable
internal fun BatchProgressPage(
    title: String,
    summary: BatchSummary?,
    rows: List<BatchRow>,
    logs: List<BatchLogLine>,
    failedLabel: String,
    doneLabel: String,
    emptyMessage: String,
    emptyHint: String,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    showCovers: Boolean = false,
    onAction: () -> Unit = {},
    onRetry: ((Any) -> Unit)? = null,
    onRetryAll: (() -> Unit)? = null,
) {
    val sections = remember(rows) { rows.groupBy { it.state.section() }.toSortedMap() }
    val newestLogs = remember(logs) { logs.keyedUniquely { "${it.timestampMillis}_${it.message.hashCode()}" }.asReversed() }
    var showLogs by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = modifier,
        topBar = { InamiTopBar(title = title, onNavigateUp = onNavigateUp) },
    ) { innerPadding ->
        if (summary == null && rows.isEmpty() && logs.isEmpty()) {
            InamiEmptyState(
                message = emptyMessage,
                hint = emptyHint,
                icon = Icons.Outlined.HourglassEmpty,
                modifier = Modifier.padding(innerPadding).fillMaxSize(),
            )
            return@Scaffold
        }
        val listState = rememberLazyListState()
        LazyColumn(
            modifier = Modifier.padding(innerPadding).fillMaxSize().scrollTopFade(listState),
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
        ) {
            if (summary != null) item(key = "summary", contentType = "summary") { SummaryCard(summary, onAction) }
            sections.forEach { (section, sectionRows) ->
                section(section, sectionRows, failedLabel, doneLabel, showCovers, onRetry, onRetryAll)
            }
            if (logs.isNotEmpty()) logSection(newestLogs, showLogs) { showLogs = !showLogs }
        }
    }
}

private enum class BatchSection { FAILED, UP_NEXT, NOT_REACHED, DONE, SKIPPED }

private fun BatchRowState.section(): BatchSection = when (this) {
    BatchRowState.FAILED -> BatchSection.FAILED
    BatchRowState.WORKING, BatchRowState.WAITING -> BatchSection.UP_NEXT
    BatchRowState.NOT_REACHED -> BatchSection.NOT_REACHED
    BatchRowState.DONE, BatchRowState.ONLINE -> BatchSection.DONE
    BatchRowState.SKIPPED -> BatchSection.SKIPPED
}

private fun LazyListScope.section(
    section: BatchSection,
    rows: List<BatchRow>,
    failedLabel: String,
    doneLabel: String,
    showCovers: Boolean,
    onRetry: ((Any) -> Unit)?,
    onRetryAll: (() -> Unit)?,
) {
    item(key = "header-$section", contentType = "header") {
        val haptic = LocalHapticController.current
        val label = when (section) {
            BatchSection.FAILED -> failedLabel
            BatchSection.UP_NEXT -> stringResource(R.string.progress_up_next)
            BatchSection.NOT_REACHED -> stringResource(R.string.progress_not_reached)
            BatchSection.DONE -> doneLabel
            BatchSection.SKIPPED -> stringResource(R.string.settings_skipped)
        }
        SegmentedListHeader(
            text = stringResource(R.string.progress_section_count, label, rows.size),
            modifier = Modifier.animateItem(),
        ) {
            if (onRetryAll != null && (section == BatchSection.FAILED || section == BatchSection.NOT_REACHED)) {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        onRetryAll()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text(stringResource(R.string.progress_try_all_again)) }
            }
        }
    }
    itemsIndexed(rows, key = { _, row -> "$section-${row.key}" }, contentType = { _, _ -> "row" }) { index, row ->
        val motion = InamiMotion.current
        BatchSongRow(
            row = row,
            index = index,
            count = rows.size,
            showCover = showCovers,
            onRetry = onRetry?.takeIf { row.state == BatchRowState.FAILED || row.state == BatchRowState.NOT_REACHED },
            modifier = Modifier.animateItem(
                fadeInSpec = motion.effects(),
                placementSpec = motion.spatial(),
                fadeOutSpec = motion.effects(),
            ),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SummaryCard(summary: BatchSummary, onAction: () -> Unit) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = cardShape(32.dp),
        color = if (summary.running) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (summary.running) colors.onPrimaryContainer else colors.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.weight(1f)) {
                    Text(
                        "%,d".format(summary.number),
                        style = MaterialTheme.typography.displayMediumEmphasized.tabularFigures(),
                        maxLines = 1,
                        modifier = Modifier.alignByBaseline(),
                    )
                    Text(
                        summary.caption,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 8.dp).alignByBaseline(),
                    )
                }
                if (summary.action != null) {
                    FilledTonalButton(
                        onClick = {
                            haptic.quickClick()
                            onAction()
                        },
                        enabled = summary.actionEnabled,
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(summary.action) }
                }
            }
            if (summary.running) {
                if (summary.fraction == null) {
                    LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    val fraction by animateFloatAsState(summary.fraction, motion.slowEffects(), label = "batchProgress")
                    LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                }
            }
            if (summary.detail != null) {
                Text(
                    summary.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { if (!summary.running) liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BatchSongRow(
    row: BatchRow,
    index: Int,
    count: Int,
    showCover: Boolean,
    onRetry: ((Any) -> Unit)?,
    modifier: Modifier,
) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val retry = onRetry?.let {
        {
            haptic.quickClick()
            it(row.key)
        }
    }
    SegmentedListItem(
        index = index,
        count = count,
        modifier = modifier,
        onClick = retry,
        onClickLabel = retry?.let { stringResource(R.string.settings_retry) },
    ) {
        if (showCover) ArtworkImage(model = row.artworkUrl, contentDescription = null, modifier = Modifier.size(48.dp))
        InamiRowText(
            title = row.title,
            detail = row.detail,
            detailColor = if (row.state == BatchRowState.FAILED) colors.error else colors.onSurfaceVariant,
        )
        when {
            row.state == BatchRowState.WORKING -> LoadingIndicator(Modifier.size(32.dp))
            retry != null -> InamiTooltip(stringResource(R.string.settings_retry)) {
                IconButton(onClick = retry, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.settings_retry), tint = colors.primary)
                }
            }
            else -> row.state.mark()?.let { (icon, tint) -> Icon(icon, contentDescription = null, tint = tint) }
        }
    }
}

@Composable
private fun BatchRowState.mark(): Pair<ImageVector, Color>? = when (this) {
    BatchRowState.DONE -> Icons.Rounded.CheckCircle to MaterialTheme.colorScheme.primary
    BatchRowState.ONLINE -> Icons.Rounded.Cloud to MaterialTheme.colorScheme.tertiary
    BatchRowState.SKIPPED -> Icons.Rounded.SkipNext to MaterialTheme.colorScheme.onSurfaceVariant
    BatchRowState.FAILED -> Icons.Rounded.ErrorOutline to MaterialTheme.colorScheme.error
    BatchRowState.WORKING, BatchRowState.WAITING, BatchRowState.NOT_REACHED -> null
}

private fun LazyListScope.logSection(
    lines: List<Keyed<BatchLogLine>>,
    open: Boolean,
    onToggle: () -> Unit,
) {
    item(key = "log-toggle", contentType = "log-toggle") {
        val haptic = LocalHapticController.current
        TextButton(
            onClick = {
                if (open) haptic.sectionClose() else haptic.sectionOpen()
                onToggle()
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.padding(top = 12.dp).animateItem(),
        ) {
            Text(if (open) stringResource(R.string.settings_hide_logs) else stringResource(R.string.settings_show_logs, lines.size))
        }
    }
    if (!open) return
    itemsIndexed(lines, key = { _, line -> "log-${line.key}" }, contentType = { _, _ -> "log" }) { _, line ->
        val entry = line.value
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp).animateItem(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                remember(entry.timestampMillis) {
                    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(entry.timestampMillis))
                },
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                entry.message,
                style = MaterialTheme.typography.bodySmall,
                color = if (entry.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

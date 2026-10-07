package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.EnrichmentRunSnapshot
import com.tanos.inami.data.EnrichmentRunState
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.ScanState
import kotlinx.coroutines.delay

internal enum class EnrichmentIndicatorMode {
    HIDDEN,
    SCANNING,
    RUNNING,
    WARNING,
    FAILED,
    SUCCESS,
}

internal data class EnrichmentIndicatorUiModel(
    val mode: EnrichmentIndicatorMode,
    val completed: Int = 0,
    val total: Int = 0,
    val failed: Int = 0,
    val description: String = "",
    val retryable: Boolean = false,
    val dismissible: Boolean = false,
) {
    val progress: Float
        get() = if (total > 0) completed.toFloat().div(total).coerceIn(0f, 1f) else 0f
}

internal fun enrichmentIndicatorUiModel(
    scanState: ScanState,
    status: EnrichmentStatus,
    run: EnrichmentRunSnapshot?,
): EnrichmentIndicatorUiModel {
    if (scanState is ScanState.Scanning) {
        return EnrichmentIndicatorUiModel(
            mode = EnrichmentIndicatorMode.SCANNING,
            description = "Scanning library",
        )
    }

    val completed = when (status) {
        is EnrichmentStatus.Processing -> status.completed
        is EnrichmentStatus.Completed -> status.enriched
        else -> run?.completedSongs ?: 0
    }
    val total = when (status) {
        is EnrichmentStatus.Processing -> status.total
        else -> run?.totalSongs ?: 0
    }
    val failed = maxOf(
        run?.warningCount ?: 0,
        when (status) {
            is EnrichmentStatus.Processing -> status.failedCategories
            is EnrichmentStatus.Failed -> status.failedCount
            is EnrichmentStatus.Completed -> status.failed
            else -> 0
        },
    )
    val mode = when (run?.state) {
        EnrichmentRunState.RUNNING,
        EnrichmentRunState.WAITING,
        -> if (failed > 0) EnrichmentIndicatorMode.WARNING else EnrichmentIndicatorMode.RUNNING
        EnrichmentRunState.PAUSED,
        EnrichmentRunState.FAILED,
        EnrichmentRunState.CANCELLED,
        -> EnrichmentIndicatorMode.FAILED
        EnrichmentRunState.COMPLETED -> EnrichmentIndicatorMode.SUCCESS
        EnrichmentRunState.COMPLETED_WITH_WARNINGS -> EnrichmentIndicatorMode.WARNING
        EnrichmentRunState.SUPERSEDED,
        EnrichmentRunState.DISMISSED,
        -> EnrichmentIndicatorMode.HIDDEN
        null -> when (status) {
            is EnrichmentStatus.Processing -> if (failed > 0) EnrichmentIndicatorMode.WARNING else EnrichmentIndicatorMode.RUNNING
            is EnrichmentStatus.Waiting -> EnrichmentIndicatorMode.RUNNING
            is EnrichmentStatus.Paused,
            is EnrichmentStatus.Failed,
            -> EnrichmentIndicatorMode.FAILED
            is EnrichmentStatus.Completed -> if (failed > 0) EnrichmentIndicatorMode.WARNING else EnrichmentIndicatorMode.SUCCESS
            EnrichmentStatus.Idle -> EnrichmentIndicatorMode.HIDDEN
        }
    }
    val terminal = run?.state in setOf(
        EnrichmentRunState.PAUSED,
        EnrichmentRunState.FAILED,
        EnrichmentRunState.CANCELLED,
        EnrichmentRunState.COMPLETED_WITH_WARNINGS,
    ) || status is EnrichmentStatus.Failed || status is EnrichmentStatus.Paused || status is EnrichmentStatus.Completed
    val description = when (mode) {
        EnrichmentIndicatorMode.HIDDEN -> ""
        EnrichmentIndicatorMode.SCANNING -> "Scanning library"
        EnrichmentIndicatorMode.RUNNING -> if (total > 0) {
            "Enriching library, $completed of $total songs"
        } else {
            "Enriching library"
        }
        EnrichmentIndicatorMode.WARNING -> "Enrichment needs attention, $completed of $total songs, $failed failed"
        EnrichmentIndicatorMode.FAILED -> "Enrichment stopped, $failed failed"
        EnrichmentIndicatorMode.SUCCESS -> "Enrichment complete, $completed songs enriched"
    }
    return EnrichmentIndicatorUiModel(
        mode = mode,
        completed = completed,
        total = total,
        failed = failed,
        description = description,
        retryable = mode in setOf(EnrichmentIndicatorMode.WARNING, EnrichmentIndicatorMode.FAILED),
        dismissible = terminal,
    )
}

@Composable
fun EnrichmentIndicator(
    onClick: () -> Unit,
    onScanClick: () -> Unit = onClick,
    modifier: Modifier = Modifier,
    viewModel: EnrichmentProgressViewModel = hiltViewModel<HiltEnrichmentProgressViewModel>(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()
    val model = enrichmentIndicatorUiModel(scanState, state.status, state.run)
    val resultKey = state.run?.runId ?: "${model.completed}:${model.failed}"
    var hiddenSuccessKey by rememberSaveable { mutableStateOf<String?>(null) }
    var hiddenAttentionKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showErrorDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(model.mode, resultKey) {
        if (model.mode == EnrichmentIndicatorMode.SUCCESS) {
            delay(SUCCESS_VISIBLE_MILLIS)
            hiddenSuccessKey = resultKey
        }
    }

    val isAttention = model.mode in setOf(EnrichmentIndicatorMode.WARNING, EnrichmentIndicatorMode.FAILED)
    val visible = model.mode != EnrichmentIndicatorMode.HIDDEN &&
        !(model.mode == EnrichmentIndicatorMode.SUCCESS && hiddenSuccessKey == resultKey) &&
        !(isAttention && hiddenAttentionKey == resultKey)
    val customActions = buildList {
        if (model.retryable) {
            add(CustomAccessibilityAction("Retry failed enrichment") {
                viewModel.retryAllFailed()
                true
            })
        }
        if (model.dismissible) {
            add(CustomAccessibilityAction("Dismiss enrichment result") {
                viewModel.dismissEnrichmentResult()
                true
            })
        }
    }
    val colors = indicatorColors(model.mode)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
        modifier = modifier,
    ) {
        Surface(
            modifier = Modifier
                .padding(16.dp)
                .size(56.dp)
                .clip(INDICATOR_SHAPE)
                .semantics(mergeDescendants = true) {
                    contentDescription = model.description
                    this.customActions = customActions
                }
                .clickable {
                    when {
                        model.mode == EnrichmentIndicatorMode.SCANNING -> onScanClick()
                        isAttention -> {
                            onClick()
                            showErrorDialog = true
                        }
                        else -> onClick()
                    }
                },
            color = colors.first,
            contentColor = colors.second,
            shape = INDICATOR_SHAPE,
            tonalElevation = 4.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                when (model.mode) {
                    EnrichmentIndicatorMode.SCANNING -> StatusProgress(colors.second)
                    EnrichmentIndicatorMode.RUNNING -> {
                        StatusProgress(colors.second, model.progress.takeIf { model.total > 0 })
                        ProgressLabel(model.completed, model.total)
                    }
                    EnrichmentIndicatorMode.WARNING -> {
                        StatusProgress(colors.second, model.progress.takeIf { model.total > 0 })
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("${model.failed} failed", fontSize = 8.sp, lineHeight = 9.sp, textAlign = TextAlign.Center)
                        }
                    }
                    EnrichmentIndicatorMode.FAILED -> Icon(
                        Icons.Default.ErrorOutline,
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                    )
                    EnrichmentIndicatorMode.SUCCESS -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(24.dp))
                        Text("${model.completed}", fontSize = 9.sp, lineHeight = 10.sp)
                    }
                    EnrichmentIndicatorMode.HIDDEN -> Unit
                }
            }
        }
    }

    if (showErrorDialog) {
        AlertDialog(
            onDismissRequest = { showErrorDialog = false },
            icon = { Icon(Icons.Default.ErrorOutline, contentDescription = null) },
            title = { Text("Metadata enrichment issue") },
            text = { Text(enrichmentErrorDialogMessage(state.status, state.run)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        hiddenAttentionKey = resultKey
                        showErrorDialog = false
                        if (model.dismissible) viewModel.dismissEnrichmentResult()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Understood")
                }
            },
        )
    }
}

internal fun enrichmentErrorDialogMessage(
    status: EnrichmentStatus,
    run: EnrichmentRunSnapshot?,
): String {
    val summary = when {
        status is EnrichmentStatus.Failed -> status.message
        status is EnrichmentStatus.Completed && status.failed > 0 ->
            "${status.failed} metadata lookups failed. Other successful matches were saved."
        status is EnrichmentStatus.Processing && status.failedCategories > 0 ->
            "${status.failedCategories} metadata lookups failed while enrichment continued."
        (run?.failedSongs ?: 0) > 0 ->
            "${run?.failedSongs} songs could not be fully enriched."
        else -> "Metadata enrichment stopped before every selected category could finish."
    }
    val reasons = run?.items.orEmpty()
        .mapNotNull { item -> item.reason?.trim()?.takeIf { it.isNotEmpty() } }
        .distinct()
        .take(3)
    return buildString {
        append(summary)
        if (reasons.isNotEmpty()) {
            append("\n\nReported reasons:\n")
            append(reasons.joinToString("\n") { "• $it" })
        }
        append("\n\nA provider may be unavailable, rate-limited, or unable to find a match. Review the failed items on this page or adjust providers before retrying.")
    }
}

@Composable
private fun StatusProgress(color: Color, progress: Float? = null) {
    if (progress == null) {
        CircularProgressIndicator(
            modifier = Modifier.size(40.dp),
            strokeWidth = 3.dp,
            color = color,
            trackColor = color.copy(alpha = 0.2f),
        )
    } else {
        CircularProgressIndicator(
            progress = { progress },
            modifier = Modifier.size(40.dp),
            strokeWidth = 3.dp,
            color = color,
            trackColor = color.copy(alpha = 0.2f),
        )
    }
}

@Composable
private fun ProgressLabel(completed: Int, total: Int) {
    Text(
        text = if (total > 0) "$completed/$total" else "$completed",
        fontSize = 9.sp,
        lineHeight = 10.sp,
        maxLines = 1,
    )
}

@Composable
private fun indicatorColors(mode: EnrichmentIndicatorMode): Pair<Color, Color> = when (mode) {
    EnrichmentIndicatorMode.WARNING -> lerp(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.errorContainer,
        0.45f,
    ) to lerp(
        MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.onErrorContainer,
        0.45f,
    )
    EnrichmentIndicatorMode.FAILED -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    EnrichmentIndicatorMode.SUCCESS -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    else -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
}

private val INDICATOR_SHAPE = RoundedCornerShape(16.dp)
private const val SUCCESS_VISIBLE_MILLIS = 6_000L

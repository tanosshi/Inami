package com.tanos.inami.feature.streaming.download

import com.tanos.inami.designsystem.InamiMotion
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.WorkflowSection
import com.tanos.inami.designsystem.component.WorkflowStatusCard
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.DownloadState
import com.tanos.inami.designsystem.LocalHapticController

@Composable
fun DownloadsScreen(
    modifier: Modifier = Modifier,
    onNavigateUp: (() -> Unit)? = null,
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var permissionRecoveryId by rememberSaveable { mutableStateOf<String?>(null) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val downloadId = permissionRecoveryId
        permissionRecoveryId = null
        if (uri != null && downloadId != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
            viewModel.retryToFolder(downloadId, uri.toString())
        }
    }
    DownloadsScreen(
        state = state,
        onCancel = viewModel::cancel,
        onRetry = viewModel::retry,
        onRecoverPermission = { id ->
            permissionRecoveryId = id
            folderPicker.launch(null)
        },
        onClearCompleted = viewModel::clearCompleted,
        onConsumeMessage = viewModel::consumeMessage,
        modifier = modifier,
        onNavigateUp = onNavigateUp,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    state: DownloadsUiState,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    onClearCompleted: () -> Unit,
    onConsumeMessage: () -> Unit,
    onRecoverPermission: (String) -> Unit = onRetry,
    modifier: Modifier = Modifier,
    onNavigateUp: (() -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(rememberTopAppBarState())

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            onConsumeMessage()
        }
    }

    val activeItems = state.items.filter { item ->
        item.state is DownloadState.Queued || item.state is DownloadState.Running
    }
    val completedCount = state.items.count { it.state is DownloadState.Completed }
    val failedCount = state.items.count {
        it.state is DownloadState.Failed ||
            it.state is DownloadState.WaitingForPermission ||
            it.state is DownloadState.Cancelled
    }
    val overallProgress = activeItems
        .map { item -> (item.state as? DownloadState.Running)?.progress?.coerceIn(0f, 1f) ?: 0f }
        .average()
        .takeUnless(Double::isNaN)
        ?.toFloat()
        ?: 0f
    val workflow = downloadsWorkflow(
        totalCount = state.items.size,
        activeCount = activeItems.size,
        completedCount = completedCount,
        failedCount = failedCount,
        activityStatus = state.activityStatus,
    )

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            InamiTopBar(
                title = "Downloads",
                onNavigateUp = onNavigateUp,
                scrollBehavior = scrollBehavior,
                actions = {
                    if (completedCount > 0) {
                        TextButton(onClick = { haptic.quickClick(); onClearCompleted() }, shapes = ButtonDefaults.shapes()) { Text("Clear completed") }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "download_status") {
                WorkflowStatusCard(
                    statusKey = workflow.key,
                    icon = workflow.icon,
                    title = workflow.title,
                    supportingText = workflow.supportingText,
                    animationSpeed = state.animationSpeed,
                    progress = overallProgress.takeIf { activeItems.isNotEmpty() },
                    indeterminateProgress = activeItems.any { item ->
                        item.state is DownloadState.Queued ||
                            (item.state as? DownloadState.Running)?.totalBytes == null
                    },
                )
            }
            item(key = "download_metrics") {
                WorkflowSection(
                    title = "Overview",
                    supportingText = "Each download stays independently cancellable or retryable.",
                    animationSpeed = state.animationSpeed,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        SummaryMetric("Active", activeItems.size)
                        SummaryMetric("Complete", completedCount)
                        SummaryMetric("Attention", failedCount)
                    }
                }
            }
            if (state.items.isEmpty()) {
                item(key = "empty") { EmptyDownloads() }
            } else {
                item(key = "downloads_heading") {
                    Text(
                        text = "Download queue",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                items(items = state.items, key = { it.id }) { item ->
                    Surface(
                        modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        DownloadRow(
                            item = item,
                            onCancel = { onCancel(item.id) },
                            onRetry = { onRetry(item.id) },
                            onRecoverPermission = { onRecoverPermission(item.id) },
                        )
                    }
                }
            }
        }
    }
}

internal data class DownloadsWorkflow(
    val key: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
    val supportingText: String,
)

internal fun downloadsWorkflow(
    totalCount: Int,
    activeCount: Int,
    completedCount: Int,
    failedCount: Int,
    activityStatus: String?,
): DownloadsWorkflow = when {
    activeCount > 0 -> DownloadsWorkflow(
        key = "running",
        icon = Icons.Filled.CloudDownload,
        title = "Downloading " + activeCount + " " + if (activeCount == 1) "item" else "items",
        supportingText = activityStatus ?: "Downloads continue in the background.",
    )
    failedCount > 0 -> DownloadsWorkflow(
        key = "attention",
        icon = Icons.Filled.ErrorOutline,
        title = failedCount.toString() + " " + if (failedCount == 1) "item needs attention" else "items need attention",
        supportingText = "Retry failed items or remove cancelled work.",
    )
    completedCount > 0 -> DownloadsWorkflow(
        key = "complete",
        icon = Icons.Filled.DownloadDone,
        title = "Downloads complete",
        supportingText = completedCount.toString() + " " +
            if (completedCount == 1) "item is ready in your library." else "items are ready in your library.",
    )
    totalCount == 0 -> DownloadsWorkflow(
        key = "empty",
        icon = Icons.Filled.CheckCircle,
        title = "No active downloads",
        supportingText = "Downloaded songs and current jobs will appear here.",
    )
    else -> DownloadsWorkflow(
        key = "idle",
        icon = Icons.Filled.CheckCircle,
        title = "Downloads are idle",
        supportingText = "There is no active work.",
    )
}

@Composable
private fun SummaryMetric(label: String, value: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value.toString(), style = MaterialTheme.typography.headlineSmall)
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun EmptyDownloads(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Queue is clear", style = MaterialTheme.typography.titleMedium)
            Text(
                "Start a download from search or an online playlist.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun DownloadsScreenEmptyPreview() {
    InamiTheme {
        DownloadsScreen(
            state = DownloadsUiState(animationSpeed = AnimationSpeed.FAST),
            onCancel = {},
            onRetry = {},
            onClearCompleted = {},
            onConsumeMessage = {},
        )
    }
}

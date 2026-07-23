package com.tanos.inami.feature.shell.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Pending
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.EnrichmentRunState
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.EnrichmentLogEntry
import com.tanos.inami.data.MetadataFileApplyPhase
import com.tanos.inami.data.MetadataFileApplyState
import com.tanos.inami.model.Song
import coil3.compose.AsyncImage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnrichmentProgressScreen(
    onNavigateUp: () -> Unit,
    onCustomizeEnricher: () -> Unit = {},
    viewModel: EnrichmentProgressViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val metadataFileApplyState by viewModel.metadataFileApplyState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val writeAccessPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
            viewModel.grantWriteAccess(uri.toString())
        }
    }
    if (metadataFileApplyState.phase !is MetadataFileApplyPhase.Idle) {
        FileApplyProgressScreen(
            state = metadataFileApplyState,
            onNavigateUp = {
                viewModel.dismissCompletedFileApply()
                onNavigateUp()
            },
            onGrantPermission = { writeAccessPicker.launch(null) },
        )
        return
    }
    val isRunning = state.status is EnrichmentStatus.Processing || state.status is EnrichmentStatus.Waiting
    val songsById = (state.pending + state.done).associateBy { it.id }
    val retrySongs = state.retries.mapNotNull { (songId, fields) ->
        songsById[songId]?.let { it to fields }
    }
    var serviceActivityExpanded by rememberSaveable { mutableStateOf(false) }
    var showResetQueueSheet by rememberSaveable { mutableStateOf(false) }
    val currentStatus = state.status
    var lastProcessingStatus by remember { mutableStateOf<EnrichmentStatus.Processing?>(null) }
    LaunchedEffect(currentStatus) {
        if (currentStatus is EnrichmentStatus.Processing) {
            lastProcessingStatus = currentStatus
        }
    }
    val displayedProcessing = when (currentStatus) {
        is EnrichmentStatus.Processing -> currentStatus
        EnrichmentStatus.Idle, is EnrichmentStatus.Waiting -> lastProcessingStatus
        is EnrichmentStatus.Completed,
        is EnrichmentStatus.Failed,
        is EnrichmentStatus.Paused,
        -> null
    }
    val retainedProcessing = displayedProcessing ?: lastProcessingStatus

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Metadata enrichment") },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showResetQueueSheet = true },
                shape = RoundedCornerShape(16.dp),
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Restart entire queue")
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                ProgressHero(
                    state = state,
                    isRunning = isRunning,
                    onPause = viewModel::stopEnrichment,
                    onResume = {
                        if (state.selectedOptions.isEmpty() && state.enabledCustomProviderCount == 0) {
                            onCustomizeEnricher()
                        }
                        else viewModel.forceRestart()
                    },
                    onRetryFailed = viewModel::retryAllFailed,
                    onDismiss = viewModel::dismissEnrichmentResult,
                )
            }

            if (retainedProcessing != null) {
                item {
                    AnimatedVisibility(
                        visible = displayedProcessing != null,
                        enter = fadeIn(tween(320)) +
                            expandVertically(tween(380), expandFrom = Alignment.Top) +
                            scaleIn(tween(380), initialScale = 0.97f),
                        exit = fadeOut(tween(220)) +
                            shrinkVertically(tween(340), shrinkTowards = Alignment.Top) +
                            scaleOut(tween(280), targetScale = 0.98f),
                        label = "now enriching visibility",
                    ) {
                        Column {
                            SectionHeader("Now enriching")
                            CurrentSongCard(
                                retainedProcessing.song,
                                retainedProcessing.step,
                                viewModel::skipCurrent,
                            )
                        }
                    }
                }
            }

            if (state.logs.isNotEmpty()) {
                item {
                    SectionHeader("Service activity")
                    ServiceLogCard(
                        logs = state.logs,
                        expanded = serviceActivityExpanded,
                        onExpandedChange = { serviceActivityExpanded = it },
                    )
                }
            }

            if (state.pending.isNotEmpty() || retrySongs.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Up next · ${state.pending.size + retrySongs.size}",
                        action = {
                            if (state.retries.isNotEmpty()) {
                                TextButton(onClick = viewModel::retryAllFailed) {
                                    Text("Retry all failed")
                                }
                            }
                        },
                    )
                }
                items(state.pending.take(12), key = { "pending:${it.id}" }) { song ->
                    SongRow(
                        song,
                        Icons.Default.Pending,
                        MaterialTheme.colorScheme.outline,
                        modifier = Modifier.animateItem(),
                    )
                }
                items(retrySongs, key = { "redo:${it.first.id}" }) { (song, fields) ->
                    SongRow(
                        song = song,
                        icon = Icons.Default.Refresh,
                        tint = MaterialTheme.colorScheme.error,
                        suffix = "[REDO: ${fields.joinToString(", ")}]",
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            if (state.done.isNotEmpty()) {
                item { SectionHeader("Enriched · ${state.done.size}") }
                items(state.done.takeLast(12).reversed(), key = { "done:${it.id}" }) { song ->
                    SongRow(
                        song,
                        Icons.Default.CheckCircle,
                        MaterialTheme.colorScheme.primary,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }

    if (showResetQueueSheet) {
        ResetEnrichmentQueueSheet(
            onDismiss = { showResetQueueSheet = false },
            onConfirm = {
                showResetQueueSheet = false
                viewModel.resetEntireQueue()
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileApplyProgressScreen(
    state: MetadataFileApplyState,
    onNavigateUp: () -> Unit,
    onGrantPermission: () -> Unit,
) {
    val phase = state.phase
    val currentSong = when (phase) {
        is MetadataFileApplyPhase.Applying -> phase.currentSong
        is MetadataFileApplyPhase.PermissionDenied -> phase.currentSong
        is MetadataFileApplyPhase.Completed,
        MetadataFileApplyPhase.Idle,
        -> null
    }
    val completed = when (phase) {
        is MetadataFileApplyPhase.Applying -> phase.completed
        is MetadataFileApplyPhase.PermissionDenied -> phase.completed
        is MetadataFileApplyPhase.Completed -> phase.total
        MetadataFileApplyPhase.Idle -> 0
    }
    val total = when (phase) {
        is MetadataFileApplyPhase.Applying -> phase.total
        is MetadataFileApplyPhase.PermissionDenied -> phase.total
        is MetadataFileApplyPhase.Completed -> phase.total
        MetadataFileApplyPhase.Idle -> state.availableSongs.size
    }
    val processed = state.availableSongs.take(completed)
    val pendingStart = (completed + if (currentSong != null) 1 else 0).coerceAtMost(state.availableSongs.size)
    val pending = state.availableSongs.drop(pendingStart)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Applying metadata") },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 28.dp),
        ) {
            if (currentSong != null) {
                item {
                    SectionHeader("Current local song")
                    CurrentSongCard(
                        song = currentSong,
                        step = if (phase is MetadataFileApplyPhase.PermissionDenied) {
                            "Waiting for write permission"
                        } else {
                            "Writing enriched tags to the file"
                        },
                        onSkip = null,
                    )
                }
            }
            item {
                MetadataFileApplyHero(phase = phase, completed = completed, total = total)
            }
            if (pending.isNotEmpty()) {
                item { SectionHeader("Up next · ${pending.size}") }
                items(pending, key = { "apply-pending:${it.id}" }) { song ->
                    SongRow(
                        song = song,
                        icon = Icons.Default.AutoAwesome,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        suffix = "Enriched",
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            if (processed.isNotEmpty()) {
                item { SectionHeader("Processed · ${processed.size}") }
                items(processed.reversed(), key = { "apply-done:${it.id}" }) { song ->
                    SongRow(
                        song = song,
                        icon = Icons.Default.CheckCircle,
                        tint = MaterialTheme.colorScheme.primary,
                        suffix = "Processed",
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }

    if (phase is MetadataFileApplyPhase.PermissionDenied) {
        ModalBottomSheet(onDismissRequest = {}) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    "Permission denied",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Inami cannot overwrite this music file. Grant access to its folder and the apply queue will continue automatically.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                phase.suggestedTreeHint?.takeIf(String::isNotBlank)?.let { hint ->
                    Text(
                        hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = onGrantPermission,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Grant permission")
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun MetadataFileApplyHero(
    phase: MetadataFileApplyPhase,
    completed: Int,
    total: Int,
) {
    val progress = if (total > 0) completed.toFloat() / total else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(500),
        label = "file apply progress",
    )
    val applied = when (phase) {
        is MetadataFileApplyPhase.Applying -> phase.applied
        is MetadataFileApplyPhase.PermissionDenied -> phase.applied
        is MetadataFileApplyPhase.Completed -> phase.applied
        MetadataFileApplyPhase.Idle -> 0
    }
    val failed = when (phase) {
        is MetadataFileApplyPhase.Applying -> phase.failed
        is MetadataFileApplyPhase.PermissionDenied -> phase.failed
        is MetadataFileApplyPhase.Completed -> phase.failed
        MetadataFileApplyPhase.Idle -> 0
    }
    val (label, detail) = when (phase) {
        is MetadataFileApplyPhase.Applying ->
            "Applying to files" to "Keep Inami open while embedded metadata is written."
        is MetadataFileApplyPhase.PermissionDenied ->
            "Write access needed" to "The current song is paused until folder access is granted."
        is MetadataFileApplyPhase.Completed ->
            "Files updated" to "${phase.applied} written successfully${if (phase.failed > 0) ", ${phase.failed} failed" else ""}."
        MetadataFileApplyPhase.Idle ->
            "Ready" to "Enriched metadata is ready to write."
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .animateContentSize(animationSpec = spring(dampingRatio = 0.9f, stiffness = 380f)),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    if (phase is MetadataFileApplyPhase.Completed) {
                        Icons.Default.CheckCircle
                    } else {
                        Icons.Default.AutoAwesome
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(42.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.76f),
                    )
                }
            }
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("$completed of $total processed", style = MaterialTheme.typography.labelLarge)
                Text("$applied applied · $failed failed", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResetEnrichmentQueueSheet(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Text("Restart the entire queue?", style = MaterialTheme.typography.titleLarge)
            }
            Text(
                "Every song will be queued for metadata enrichment again. Nothing will be lost—your existing metadata stays in place while providers check for updates.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("Cancel")
                }
                Button(onClick = onConfirm, modifier = Modifier.weight(1f)) {
                    Text("Restart queue")
                }
            }
        }
    }
}

@Composable
private fun ServiceLogCard(
    logs: List<EnrichmentLogEntry>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
) {
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(220),
        label = "service activity arrow",
    )
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .animateContentSize(
                animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f),
            ),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)),
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (expanded) "All recent activity" else "Latest 2 activities",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { onExpandedChange(!expanded) }) {
                    Text(if (expanded) "Collapse" else "Show all")
                    Icon(
                        Icons.Default.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.graphicsLayer { rotationZ = arrowRotation },
                    )
                }
            }
            AnimatedContent(
                targetState = expanded,
                transitionSpec = {
                    (fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 10 }) togetherWith
                        (fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it / 12 })
                },
                label = "service activity expansion",
            ) { showAll ->
                Column {
                    val visibleLogs = if (showAll) logs.reversed() else logs.takeLast(2).reversed()
                    visibleLogs.forEach { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                if (entry.isError) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = if (entry.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                entry.message,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressHero(
    state: EnrichmentProgressUiState,
    isRunning: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetryFailed: () -> Unit,
    onDismiss: () -> Unit,
) {
    val status = state.status
    val run = state.run
    val completed = when (status) {
        is EnrichmentStatus.Processing -> status.completed
        is EnrichmentStatus.Completed -> status.enriched
        else -> run?.completedSongs ?: state.done.size
    }
    val total = (status as? EnrichmentStatus.Processing)?.total?.takeIf { it > 0 }
        ?: run?.totalSongs?.takeIf { it > 0 }
        ?: state.totalCount
    val warningCount = maxOf(
        run?.warningCount ?: 0,
        when (status) {
            is EnrichmentStatus.Processing -> status.failedCategories
            is EnrichmentStatus.Failed -> status.failedCount
            is EnrichmentStatus.Completed -> status.failed
            else -> 0
        },
    )
    val completedWithWarnings = run?.state == EnrichmentRunState.COMPLETED_WITH_WARNINGS ||
        (status is EnrichmentStatus.Completed && warningCount > 0)
    val failedOrStopped = run?.state in setOf(
        EnrichmentRunState.FAILED,
        EnrichmentRunState.CANCELLED,
    ) || status is EnrichmentStatus.Failed
    val needsAttention = completedWithWarnings || failedOrStopped || status is EnrichmentStatus.Paused
    val progress = if (total > 0) (completed.toFloat() / total).coerceIn(0f, 1f) else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(500),
        label = "enrichment progress",
    )
    val (label, detail) = when {
        completedWithWarnings -> "Completed with warnings" to "$completed succeeded · $warningCount failed"
        failedOrStopped -> "Needs attention" to ((status as? EnrichmentStatus.Failed)?.message ?: "Enrichment stopped")
        status is EnrichmentStatus.Processing -> "Running" to "You can leave Inami, we'll keep working in the background."
        status is EnrichmentStatus.Waiting -> status.reason to "The queue will resume automatically."
        status is EnrichmentStatus.Paused -> "Paused" to "Your place is safe. Resume whenever you're ready."
        status is EnrichmentStatus.Completed -> "All done" to "${status.enriched} songs enriched"
        else -> "Ready" to "Start enrichment to fill in artwork, lyrics, tags and more."
    }

    val heroColor by animateColorAsState(
        targetValue = when {
            needsAttention -> MaterialTheme.colorScheme.errorContainer
            status is EnrichmentStatus.Completed -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.primaryContainer
        },
        animationSpec = tween(350),
        label = "enrichment panel color",
    )
    val heroPadding by animateDpAsState(
        targetValue = if (isRunning) 22.dp else 20.dp,
        animationSpec = tween(260),
        label = "enrichment panel padding",
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .animateContentSize(animationSpec = spring(dampingRatio = 0.9f, stiffness = 380f)),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = heroColor),
    ) {
        Column(
            modifier = Modifier.padding(heroPadding),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier = Modifier.size(48.dp).background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        CircleShape,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                AnimatedContent(
                    targetState = label to detail,
                    modifier = Modifier.weight(1f),
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInVertically(tween(240)) { it / 5 }) togetherWith
                            (fadeOut(tween(120)) + slideOutVertically(tween(180)) { -it / 5 })
                    },
                    label = "enrichment status text",
                ) { (animatedLabel, animatedDetail) ->
                    Column {
                        Text(animatedLabel, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            animatedDetail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${(animatedProgress * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                    Text("$completed of $total songs", style = MaterialTheme.typography.labelLarge)
                }
            }

            AnimatedContent(
                targetState = Triple(isRunning, needsAttention, status is EnrichmentStatus.Paused),
                modifier = Modifier.fillMaxWidth(),
                transitionSpec = {
                    (fadeIn(tween(220)) + scaleIn(tween(260), initialScale = 0.96f)) togetherWith
                        (fadeOut(tween(130)) + scaleOut(tween(170), targetScale = 0.98f))
                },
                label = "enrichment controls",
            ) { (running, attention, paused) ->
                when {
                    running -> OutlinedButton(onClick = onPause, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Pause, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text("Pause enrichment")
                    }
                    paused -> Button(onClick = onResume, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text("Resume enrichment")
                    }
                    attention -> Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(onClick = onRetryFailed, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Retry failed")
                        }
                        TextButton(onClick = onDismiss) {
                            Text("Dismiss")
                        }
                    }
                    else -> Button(onClick = onResume, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text("Run enrichment")
                    }
                }
            }
        }
    }
}

@Composable
private fun CurrentSongCard(song: Song, step: String, onSkip: (() -> Unit)?) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .animateContentSize(animationSpec = spring(dampingRatio = 0.9f, stiffness = 380f)),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AnimatedContent(
                targetState = song,
                contentKey = { it.id },
                transitionSpec = {
                    (fadeIn(tween(420)) +
                        scaleIn(tween(420), initialScale = 0.99f) +
                        slideInVertically(tween(420)) { it / 10 }) togetherWith
                        (fadeOut(tween(260)) +
                            slideOutVertically(tween(260)) { -it / 14 }) using
                        SizeTransform(clip = false)
                },
                label = "current song fade through",
            ) { animatedSong ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (animatedSong.artworkUri != null) {
                            AsyncImage(
                                model = animatedSong.artworkUri,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Icon(
                                Icons.Default.MusicNote,
                                contentDescription = null,
                                modifier = Modifier.size(30.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            animatedSong.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            animatedSong.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.25.dp)
                    Column {
                        Text("Current step", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        AnimatedContent(
                            targetState = step,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(100)) },
                            label = "current enrichment step",
                        ) { animatedStep ->
                            Text(animatedStep, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            if (onSkip != null) {
                TextButton(onClick = onSkip, modifier = Modifier.align(Alignment.End).height(38.dp)) {
                    Icon(Icons.Default.FastForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Skip this song")
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    action: @Composable () -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                modifier = Modifier.weight(1f).padding(vertical = 14.dp),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            action()
        }
    }
}

@Composable
private fun SongRow(
    song: Song,
    icon: ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    suffix: String? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = if (suffix == null) song.title else "${song.title} $suffix",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (suffix == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
            )
            Text(
                song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

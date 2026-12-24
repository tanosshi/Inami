package com.tanos.inami.feature.shell.settings

import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.foundation.lazy.rememberLazyListState
import com.tanos.inami.designsystem.InamiMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.filled.Tune
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListItem
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Pending
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.data.EnrichmentLogEntry
import com.tanos.inami.data.MetadataFileApplyPhase
import com.tanos.inami.data.MetadataFileApplyState
import com.tanos.inami.data.SongInfoMiss
import com.tanos.inami.data.SongInfoState
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.Song
import coil3.compose.AsyncImage
import com.tanos.inami.designsystem.LocalHapticController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnrichmentProgressScreen(
    onNavigateUp: () -> Unit,
    onCustomizeEnricher: () -> Unit = {},
    onGrantWriteAccess: (() -> Unit)? = null,
    viewModel: EnrichmentProgressViewModel,
) {
    val haptic = LocalHapticController.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val metadataFileApplyState by viewModel.metadataFileApplyState.collectAsStateWithLifecycle()

    if (metadataFileApplyState.phase !is MetadataFileApplyPhase.Idle) {
        FileApplyProgressScreen(
            state = metadataFileApplyState,
            onNavigateUp = {
                viewModel.dismissCompletedFileApply()
                onNavigateUp()
            },
            onGrantPermission = onGrantWriteAccess,
            onStop = viewModel::stopFileApply,
        )
        return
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

    val motion = InamiMotion.current
    Scaffold(
        topBar = {
            InamiTopBar(
                title = "Metadata enrichment",
                onNavigateUp = onNavigateUp,
                navigationLabel = "Back",
                actions = {
                    InamiTooltip("Enricher sources") {
                        IconButton(
                            onClick = { haptic.quickClick(); onCustomizeEnricher() },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = "Enricher sources")
                        }
                    }
                    InamiTooltip("Restart entire queue") {
                        IconButton(
                            onClick = { haptic.sectionOpen(); showResetQueueSheet = true },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Restart entire queue")
                        }
                    }
                },
            )
        },
    ) { padding ->
        val listState = rememberLazyListState()
        val scope = state.scope
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).scrollTopFade(listState),
            state = listState,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
        ) {
            item(key = "hero") {
                EnrichmentHero(
                    state = state,
                    onPause = viewModel::pauseEnrichment,
                    onStop = viewModel::endEnrichment,
                    onResume = {
                        if (state.hasSources) viewModel.forceRestart() else onCustomizeEnricher()
                    },
                    onRun = viewModel::runSelected,
                    onRetryFailed = viewModel::retryAllFailed,
                    onDismiss = viewModel::dismissEnrichmentResult,
                    onCustomize = onCustomizeEnricher,
                )
            }

            if (scope == EnrichmentScope.IDLE && state.backlogCount > 0) {
                item(key = "kinds") {
                    Column {
                        SectionHeader("Fill in")
                        KindPicker(state = state, onToggle = viewModel::setKindIncluded, onCustomize = onCustomizeEnricher)
                    }
                }
            }

            if (retainedProcessing != null) {
                item(key = "current") {
                    AnimatedVisibility(
                        visible = displayedProcessing != null,
                        enter = fadeIn(motion.effects()) +
                            expandVertically(motion.spatial(), expandFrom = Alignment.Top) +
                            scaleIn(motion.spatial(), initialScale = 0.97f),
                        exit = fadeOut(motion.effects()) +
                            shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top) +
                            scaleOut(motion.spatial(), targetScale = 0.98f),
                        label = "now enriching visibility",
                    ) {
                        Column {
                            SectionHeader("Now enriching")
                            CurrentSongCard(
                                retainedProcessing.song,
                                retainedProcessing.step,
                                { viewModel.skipSong(retainedProcessing.song.id) },
                            )
                        }
                    }
                }
            }

            if (state.misses.isNotEmpty()) {
                item(key = "retry-header") {
                    SectionHeader(
                        title = "Without a result · ${state.missCount}",
                        action = {
                            TextButton(onClick = { haptic.quickClick(); viewModel.retryAllFailed() }, shapes = ButtonDefaults.shapes()) {
                                Text("Retry all")
                            }
                        },
                    )
                }
                itemsIndexed(state.misses, key = { _, it -> "redo:${it.song.id}" }) { index, miss ->
                    SongRow(
                        song = miss.song,
                        index = index,
                        count = state.misses.size,
                        icon = Icons.Default.ErrorOutline,
                        tint = if (miss.unanswered.isEmpty()) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.error,
                        detail = miss.describe(),
                        modifier = Modifier.animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = motion.effects()),
                    )
                }
            }

            val pendingTitle = when {
                state.runCoversBacklog -> "Up next · ${(state.runTotal - state.runCompleted).coerceAtLeast(0)}"
                scope == EnrichmentScope.BATCH -> null
                else -> "Not enriched yet · ${state.backlogCount}"
            }
            if (pendingTitle != null && state.pending.isNotEmpty()) {
                item(key = "pending-header") { SectionHeader(pendingTitle) }
                val shown = state.pending.take(12)
                itemsIndexed(shown, key = { _, it -> "pending:${it.id}" }) { index, song ->
                    SongRow(
                        song = song,
                        index = index,
                        count = shown.size,
                        icon = Icons.Default.Pending,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = motion.effects()),
                    )
                }
            }

            if (state.done.isNotEmpty()) {
                item(key = "done-header") { SectionHeader("Recently enriched · ${state.enrichedCount} in total") }
                val shown = state.done.takeLast(12).reversed()
                itemsIndexed(shown, key = { _, it -> "done:${it.id}" }) { index, song ->
                    SongRow(
                        song = song,
                        index = index,
                        count = shown.size,
                        icon = Icons.Default.CheckCircle,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = motion.effects()),
                    )
                }
            }

            if (state.logs.isNotEmpty()) {
                item(key = "logs") {
                    SectionHeader("Service activity")
                    ServiceLogCard(
                        logs = state.logs,
                        expanded = serviceActivityExpanded,
                        onExpandedChange = { serviceActivityExpanded = it },
                    )
                }
            }
        }
    }

    if (showResetQueueSheet) {
        ResetEnrichmentQueueDialog(
            onDismiss = { showResetQueueSheet = false },
            onConfirm = {
                showResetQueueSheet = false
                viewModel.resetEntireQueue()
            },
        )
    }
}

private val SongInfoMiss.unanswered: List<CustomProviderCategory>
    get() = kinds.filterValues { it == SongInfoState.FAILED }.keys.toList()

private fun SongInfoMiss.describe(): String {
    val unanswered = unanswered
    val notFound = kinds.keys - unanswered.toSet()
    return listOfNotNull(
        notFound.takeIf { it.isNotEmpty() }?.let { "Not found: ${it.joinToString { kind -> kind.noun }}" },
        unanswered.takeIf { it.isNotEmpty() }?.let { "No answer: ${it.joinToString { kind -> kind.noun }}" },
    ).joinToString(" · ")
}

private val CustomProviderCategory.noun: String
    get() = when (this) {
        CustomProviderCategory.LYRICS -> "lyrics"
        CustomProviderCategory.COVERS -> "cover"
        CustomProviderCategory.ARTIST_COVERS -> "artist photo"
        CustomProviderCategory.TAGS -> "genre"
        CustomProviderCategory.COMMENTS -> "comments"
    }

@Composable
private fun ResetEnrichmentQueueDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val haptic = LocalHapticController.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = {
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
                Text("Restart the entire queue?")
            }
        },
        text = {
            Text(
                "Every song is looked up again, also those that already have everything. What you typed yourself stays.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Button(onClick = { haptic.successPulse(); onConfirm() }, shapes = ButtonDefaults.shapes()) {
                Text("Restart queue")
            }
        },
        dismissButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileApplyProgressScreen(
    state: MetadataFileApplyState,
    onNavigateUp: () -> Unit,
    onGrantPermission: (() -> Unit)?,
    onStop: () -> Unit,
) {
    val haptic = LocalHapticController.current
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
            InamiTopBar(
                title = "Applying metadata",
                onNavigateUp = onNavigateUp,
                navigationLabel = "Back",
            )
        },
    ) { padding ->
        val listState = rememberLazyListState()
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).scrollTopFade(listState),
            state = listState,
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
                itemsIndexed(pending, key = { _, it -> "apply-pending:${it.id}" }) { index, song ->
                    SongRow(
                        song = song,
                        index = index,
                        count = pending.size,
                        icon = Icons.Default.AutoAwesome,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                    )
                }
            }
            if (processed.isNotEmpty()) {
                item { SectionHeader("Processed · ${processed.size}") }
                val processedShown = processed.reversed()
                itemsIndexed(processedShown, key = { _, it -> "apply-done:${it.id}" }) { index, song ->
                    SongRow(
                        song = song,
                        index = index,
                        count = processedShown.size,
                        icon = Icons.Default.CheckCircle,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                    )
                }
            }
        }
    }

    if (phase is MetadataFileApplyPhase.PermissionDenied && onGrantPermission != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = onStop,
            title = { Text("Inami can't write here yet") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        "Allow access to the folder of this song and writing goes on by itself. Not now stops here; files that are done stay done.",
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
                }
            },
            confirmButton = {
                Button(onClick = { haptic.quickClick(); onGrantPermission() }, shapes = ButtonDefaults.shapes()) {
                    Text("Choose folder")
                }
            },
            dismissButton = {
                TextButton(onClick = { haptic.quickClick(); onStop() }, shapes = ButtonDefaults.shapes()) { Text("Not now") }
            },
        )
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
        animationSpec = InamiMotion.current.slowEffects(),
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
            if (phase.applied + phase.failed < phase.total) {
                "Stopped" to "${phase.applied} of ${phase.total} files written. The rest are unchanged."
            } else {
                "Files updated" to "${phase.applied} written${if (phase.failed > 0) ", ${phase.failed} failed" else ""}."
            }
        MetadataFileApplyPhase.Idle ->
            "Ready" to "Enriched metadata is ready to write."
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .animateContentSize(animationSpec = InamiMotion.current.tuned(dampingRatio = 0.9f, stiffness = 380f)),
        shape = MaterialTheme.shapes.extraLarge,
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
                    Text(label, style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.76f),
                    )
                }
            }
            LinearWavyProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("$completed of $total processed", style = MaterialTheme.typography.labelLarge)
                Text("$applied applied · $failed failed", style = MaterialTheme.typography.labelLarge)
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
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = InamiMotion.current.spatial(),
        label = "service activity arrow",
    )
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .animateContentSize(
                animationSpec = InamiMotion.current.tuned(dampingRatio = 0.88f, stiffness = 420f),
            ),
        shape = MaterialTheme.shapes.largeIncreased,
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
                TextButton(onClick = { haptic.quickClick(); onExpandedChange(!expanded) }, shapes = ButtonDefaults.shapes()) {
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
                    (fadeIn(motion.effects()) + slideInVertically(motion.spatial()) { it / 10 }) togetherWith
                        (fadeOut(motion.fastEffects()) + slideOutVertically(motion.spatial()) { -it / 12 })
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
private fun CurrentSongCard(song: Song, step: String, onSkip: (() -> Unit)?) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .animateContentSize(animationSpec = InamiMotion.current.tuned(dampingRatio = 0.9f, stiffness = 380f)),
        shape = MaterialTheme.shapes.largeIncreased,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AnimatedContent(
                targetState = song,
                contentKey = { it.id },
                transitionSpec = {
                    (fadeIn(motion.slowEffects()) +
                        scaleIn(motion.slowSpatial(), initialScale = 0.99f) +
                        slideInVertically(motion.slowSpatial()) { it / 10 }) togetherWith
                        (fadeOut(motion.effects()) +
                            slideOutVertically(motion.spatial()) { -it / 14 }) using
                        SizeTransform(clip = false)
                },
                label = "current song fade through",
            ) { animatedSong ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(MaterialTheme.shapes.large)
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
                            style = MaterialTheme.typography.titleMediumEmphasized,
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
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(18.dp))
                    Column {
                        Text("Current step", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        AnimatedContent(
                            targetState = step,
                            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                            label = "current enrichment step",
                        ) { animatedStep ->
                            Text(animatedStep, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            if (onSkip != null) {
                TextButton(onClick = { haptic.quickClick(); onSkip() }, modifier = Modifier.align(Alignment.End).heightIn(min = 38.dp), shapes = ButtonDefaults.shapes()) {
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
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
        )
        action()
    }
}

@Composable
private fun SongRow(
    song: Song,
    index: Int,
    count: Int,
    icon: ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    detail: String? = null,
    modifier: Modifier = Modifier,
) {
    SegmentedListItem(
        index = index,
        count = count,
        modifier = modifier.padding(horizontal = 16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 10.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Box(
            modifier = Modifier.size(44.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            if (song.artworkUri != null) {
                AsyncImage(model = song.artworkUri, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Icon(Icons.Default.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                detail ?: song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = if (detail != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

package com.tanos.inami.feature.streaming.download

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.data.downloadFolderPickerStart
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadState

@Composable
fun DownloadsScreen(
    modifier: Modifier = Modifier,
    onNavigateUp: (() -> Unit)? = null,
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.setDownloadFolder(uri.toString())
    }
    val chooseFolder = { folderPicker.launch(downloadFolderPickerStart(state.downloadTreeUri)) }
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshFolder()
        onPauseOrDispose {}
    }
    DownloadsScreen(
        state = state,
        actions = DownloadsActions(
            onCancel = viewModel::cancel,
            onRetry = viewModel::retry,
            onPause = viewModel::pause,
            onResume = viewModel::resume,
            onRecoverPermission = { id -> if (state.folderReady) viewModel.retry(id) else chooseFolder() },
            onPauseAll = viewModel::pauseAll,
            onResumeAll = viewModel::resumeAll,
            onCancelAll = viewModel::cancelAll,
            onRetryFailed = viewModel::retryFailed,
            onClearCompleted = viewModel::clearCompleted,
            onWifiOnlyChange = viewModel::setWifiOnly,
            onUseMobileData = viewModel::useMobileData,
            onMaxConcurrentChange = viewModel::setMaxConcurrentDownloads,
            onFormatChange = viewModel::setDefaultFormat,
            onChooseFolder = chooseFolder,
            onConsumeMessage = viewModel::consumeMessage,
        ),
        modifier = modifier,
        onNavigateUp = onNavigateUp,
    )
}

data class DownloadsActions(
    val onCancel: (String) -> Unit = {},
    val onRetry: (String) -> Unit = {},
    val onPause: (String) -> Unit = {},
    val onResume: (String) -> Unit = {},
    val onRecoverPermission: (String) -> Unit = onRetry,
    val onPauseAll: () -> Unit = {},
    val onResumeAll: () -> Unit = {},
    val onCancelAll: () -> Unit = {},
    val onRetryFailed: () -> Unit = {},
    val onClearCompleted: () -> Unit = {},
    val onWifiOnlyChange: (Boolean) -> Unit = {},
    val onUseMobileData: () -> Unit = {},
    val onMaxConcurrentChange: (Int) -> Unit = {},
    val onFormatChange: (DownloadFormat) -> Unit = {},
    val onChooseFolder: () -> Unit = {},
    val onConsumeMessage: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DownloadsScreen(
    state: DownloadsUiState,
    actions: DownloadsActions,
    modifier: Modifier = Modifier,
    onNavigateUp: (() -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(rememberTopAppBarState())
    var filter by rememberSaveable { mutableStateOf(DownloadFilter.ALL) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(it)
            actions.onConsumeMessage()
        }
    }

    val counts = remember(state.items) { DownloadCounts.of(state.items) }
    val visibleItems = remember(state.items, filter) { state.items.filter { filter.accepts(it.state) } }
    val workflow = downloadsWorkflow(
        totalCount = state.items.size,
        activeCount = counts.active,
        completedCount = counts.saved,
        failedCount = counts.issues,
        activityStatus = state.activityStatus,
        pausedCount = counts.paused,
        waitingForWifi = counts.active > 0 && counts.waitingForWifi == counts.active,
    )

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            InamiTopBar(
                title = "Downloads",
                onNavigateUp = onNavigateUp,
                scrollBehavior = scrollBehavior,
                actions = {
                    AnimatedVisibility(visible = counts.finished > 0, enter = fadeIn(motion.effects()), exit = fadeOut(motion.fastEffects())) {
                        InamiTooltip("Clear finished") {
                            IconButton(onClick = { haptic.quickClick(); actions.onClearCompleted() }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.ClearAll, contentDescription = "Clear finished")
                            }
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        ) {
            item(key = "folder_notice", contentType = "notice") {
                val waiting = remember(state.items) { state.items.count { it.state is DownloadState.WaitingForPermission } }
                // Keeps its words while it leaves.
                var shown by remember { mutableStateOf(DownloadFolderProblem.NO_ACCESS to 0) }
                state.folderProblem?.let { problem -> if (shown != problem to waiting) shown = problem to waiting }
                AnimatedVisibility(
                    visible = state.loaded && state.folderProblem != null,
                    enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                    exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
                ) {
                    DownloadFolderNotice(
                        problem = shown.first,
                        treeUri = state.downloadTreeUri,
                        waiting = shown.second,
                        onChooseFolder = actions.onChooseFolder,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
            }
            item(key = "hero", contentType = "hero") {
                DownloadsHero(
                    workflow = workflow,
                    counts = counts,
                    onPauseAll = actions.onPauseAll,
                    onResumeAll = actions.onResumeAll,
                    onCancelAll = actions.onCancelAll,
                    onUseMobileData = actions.onUseMobileData,
                )
            }
            item(key = "options_header", contentType = "header") { SegmentedListHeader("Download options") }
            item(key = "options", contentType = "options") {
                DownloadPreferences(
                    state = state,
                    onWifiOnlyChange = actions.onWifiOnlyChange,
                    onMaxConcurrentChange = actions.onMaxConcurrentChange,
                    onFormatChange = actions.onFormatChange,
                    onChooseFolder = actions.onChooseFolder,
                )
            }
            item(key = "queue_header", contentType = "header") {
                SegmentedListHeader("Queue") {
                    AnimatedVisibility(
                        visible = counts.failed > 0,
                        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
                    ) {
                        TextButton(onClick = { haptic.quickClick(); actions.onRetryFailed() }, shapes = ButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text("Retry failed")
                        }
                    }
                }
            }
            when {
                !state.loaded -> item(key = "loading", contentType = "state") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
                        LoadingIndicator()
                    }
                }
                state.items.isEmpty() -> item(key = "empty", contentType = "state") {
                    InamiEmptyState(
                        message = "No downloads yet",
                        icon = Icons.Rounded.CloudDownload,
                        hint = "Download a song from search, a playlist or the player. It shows up here while it saves.",
                        compact = true,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
                else -> {
                    item(key = "filters", contentType = "filters") {
                        InamiConnectedChoiceGroup(
                            options = DownloadFilter.entries,
                            selected = filter,
                            onSelect = { filter = it },
                            label = { option ->
                                val count = counts.countFor(option, state.items.size)
                                if (count > 0) "${option.label} $count" else option.label
                            },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        )
                    }
                    if (visibleItems.isEmpty()) {
                        item(key = "filtered_empty_${filter.name}", contentType = "state") {
                            InamiEmptyState(
                                message = filter.emptyMessage(),
                                icon = Icons.Rounded.Inbox,
                                compact = true,
                                modifier = Modifier.animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = motion.fastEffects()),
                            )
                        }
                    }
                    itemsIndexed(visibleItems, key = { _, item -> item.id }, contentType = { _, _ -> "download" }) { index, item ->
                        DownloadRow(
                            item = item,
                            index = index,
                            count = visibleItems.size,
                            waitingForWifi = item.waitsForWifi,
                            onCancel = { actions.onCancel(item.id) },
                            onRetry = { actions.onRetry(item.id) },
                            onPause = { actions.onPause(item.id) },
                            onResume = { actions.onResume(item.id) },
                            onRecoverPermission = { actions.onRecoverPermission(item.id) },
                            modifier = Modifier
                                .padding(bottom = 3.dp)
                                .animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = motion.fastEffects()),
                        )
                    }
                }
            }
        }
    }
}

private fun DownloadFilter.emptyMessage(): String = when (this) {
    DownloadFilter.ALL -> "No downloads yet"
    DownloadFilter.ACTIVE -> "Nothing downloading"
    DownloadFilter.SAVED -> "No saved songs yet"
    DownloadFilter.ISSUES -> "No problems"
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DownloadsHero(
    workflow: DownloadsWorkflow,
    counts: DownloadCounts,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onCancelAll: () -> Unit,
    onUseMobileData: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val busy = counts.active > 0
    val waitingForWifi = busy && counts.waitingForWifi == counts.active
    val container = if (busy) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val content = if (busy) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Surface(
        shape = cardShapes.extraLarge,
        color = container,
        contentColor = content,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = cardShapes.large, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)) {
                    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                        AnimatedContent(
                            targetState = workflow.icon,
                            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                            label = "downloadsHeroIcon",
                        ) { icon -> Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp)) }
                    }
                }
                AnimatedContent(
                    targetState = workflow,
                    transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                    contentKey = { it.key to it.title },
                    label = "downloadsHeroText",
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                ) { shown ->
                    Column {
                        Text(shown.title, style = MaterialTheme.typography.titleLargeEmphasized)
                        Text(
                            shown.supportingText,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = busy && !waitingForWifi,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
            ) {
                Column {
                    Spacer(Modifier.height(16.dp))
                    if (counts.anyIndeterminate && counts.overallProgress <= 0f) {
                        LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        LinearWavyProgressIndicator(progress = { counts.overallProgress }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            AnimatedVisibility(
                visible = busy || counts.paused > 0,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val action = when {
                        waitingForWifi -> HeroAction.USE_MOBILE_DATA
                        counts.active == 0 -> HeroAction.RESUME
                        else -> HeroAction.PAUSE
                    }
                    Button(
                        onClick = {
                            haptic.quickClick()
                            when (action) {
                                HeroAction.USE_MOBILE_DATA -> onUseMobileData()
                                HeroAction.RESUME -> onResumeAll()
                                HeroAction.PAUSE -> onPauseAll()
                            }
                        },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1.4f).height(ButtonDefaults.MediumContainerHeight),
                        contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
                    ) {
                        AnimatedContent(
                            targetState = action,
                            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                            label = "heroAction",
                        ) { shown ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    shown.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.iconSizeFor(ButtonDefaults.MediumContainerHeight)),
                                )
                                Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(ButtonDefaults.MediumContainerHeight)))
                                Text(
                                    shown.label,
                                    style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight),
                                )
                            }
                        }
                    }
                    FilledTonalButton(
                        onClick = { haptic.quickClick(); onCancelAll() },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f).height(ButtonDefaults.MediumContainerHeight),
                        contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
                    ) {
                        Icon(
                            Icons.Rounded.Stop,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.iconSizeFor(ButtonDefaults.MediumContainerHeight)),
                        )
                        Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(ButtonDefaults.MediumContainerHeight)))
                        Text("Stop all", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
                    }
                }
            }
            if (counts.paused > 0 && counts.active > 0) {
                TextButton(
                    onClick = { haptic.quickClick(); onResumeAll() },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Text(if (counts.paused == 1) "Resume 1 paused" else "Resume ${counts.paused} paused")
                }
            }
        }
    }
}

private enum class HeroAction(val label: String, val icon: ImageVector) {
    USE_MOBILE_DATA("Download now", Icons.Rounded.SignalCellularAlt),
    RESUME("Resume all", Icons.Rounded.PlayArrow),
    PAUSE("Pause all", Icons.Rounded.Pause),
}

internal data class DownloadsWorkflow(
    val key: String,
    val icon: ImageVector,
    val title: String,
    val supportingText: String,
)

internal fun downloadsWorkflow(
    totalCount: Int,
    activeCount: Int,
    completedCount: Int,
    failedCount: Int,
    activityStatus: String?,
    pausedCount: Int = 0,
    waitingForWifi: Boolean = false,
): DownloadsWorkflow = when {
    waitingForWifi -> DownloadsWorkflow(
        key = "wifi",
        icon = Icons.Rounded.WifiOff,
        title = "Waiting for Wi-Fi",
        supportingText = "$activeCount ${if (activeCount == 1) "song starts" else "songs start"} on Wi-Fi. Download now uses mobile data.",
    )
    activeCount > 0 -> DownloadsWorkflow(
        key = "running",
        icon = Icons.Rounded.CloudDownload,
        title = "Downloading " + activeCount + " " + if (activeCount == 1) "item" else "items",
        supportingText = activityStatus ?: "Downloads continue in the background.",
    )
    pausedCount > 0 -> DownloadsWorkflow(
        key = "paused",
        icon = Icons.Rounded.PauseCircle,
        title = "Downloads paused",
        supportingText = "$pausedCount ${if (pausedCount == 1) "song waits" else "songs wait"} for you to resume.",
    )
    failedCount > 0 -> DownloadsWorkflow(
        key = "attention",
        icon = Icons.Rounded.ErrorOutline,
        title = failedCount.toString() + " " + if (failedCount == 1) "item needs attention" else "items need attention",
        supportingText = "Retry failed items or clear them from the list.",
    )
    completedCount > 0 -> DownloadsWorkflow(
        key = "complete",
        icon = Icons.Rounded.DownloadDone,
        title = "Downloads complete",
        supportingText = completedCount.toString() + " " +
            if (completedCount == 1) "item is ready in your library." else "items are ready in your library.",
    )
    totalCount == 0 -> DownloadsWorkflow(
        key = "empty",
        icon = Icons.Rounded.CheckCircle,
        title = "No active downloads",
        supportingText = "Downloaded songs and current jobs will appear here.",
    )
    else -> DownloadsWorkflow(
        key = "idle",
        icon = Icons.Rounded.CheckCircle,
        title = "Downloads are idle",
        supportingText = "There is no active work.",
    )
}

@Preview(showBackground = true)
@Composable
private fun DownloadsScreenEmptyPreview() {
    InamiTheme {
        DownloadsScreen(
            state = DownloadsUiState(loaded = true, animationSpeed = AnimationSpeed.FAST),
            actions = DownloadsActions(),
        )
    }
}

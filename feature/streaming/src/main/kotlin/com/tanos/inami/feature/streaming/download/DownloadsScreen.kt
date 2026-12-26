package com.tanos.inami.feature.streaming.download

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
import com.tanos.inami.designsystem.component.InamiEmptyState
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.DownloadFormat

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
    var showOptions by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable(
        stateSaver = listSaver<Set<DownloadSection>, String>(
            save = { sections -> sections.map { it.name } },
            restore = { names -> DownloadSection.entries.filterTo(mutableSetOf()) { it.name in names } },
        ),
    ) { mutableStateOf(emptySet()) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(it)
            actions.onConsumeMessage()
        }
    }

    val counts = remember(state.items) { DownloadCounts.of(state.items) }
    val groups = remember(state.items, expanded) { state.items.toGroups(expanded) }
    var batchSize by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(counts.remaining, state.loaded) {
        if (state.loaded) batchSize = if (counts.remaining == 0) 0 else maxOf(batchSize, counts.remaining)
    }
    val hero = heroState(counts, batchSize)
    val shownHero = rememberLastShown(hero)

    if (showOptions) {
        DownloadOptionsSheet(
            state = state,
            onWifiOnlyChange = actions.onWifiOnlyChange,
            onMaxConcurrentChange = actions.onMaxConcurrentChange,
            onFormatChange = actions.onFormatChange,
            onChooseFolder = actions.onChooseFolder,
            onDismiss = { showOptions = false },
        )
    }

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
                    InamiTooltip("Download options") {
                        IconButton(onClick = { haptic.quickClick(); showOptions = true }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.Settings, contentDescription = "Download options")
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
                // Keeps its words while it leaves.
                var shown by remember { mutableStateOf(DownloadFolderProblem.NO_ACCESS to 0) }
                state.folderProblem?.let { problem ->
                    if (shown != problem to counts.waitingForFolder) shown = problem to counts.waitingForFolder
                }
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
                AnimatedVisibility(
                    visible = hero != null,
                    enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                    exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
                ) {
                    if (shownHero != null) {
                        DownloadsHero(
                            state = shownHero,
                            onPauseAll = actions.onPauseAll,
                            onResumeAll = actions.onResumeAll,
                            onCancelAll = actions.onCancelAll,
                            onUseMobileData = actions.onUseMobileData,
                        )
                    }
                }
            }
            when {
                !state.loaded -> item(key = "loading", contentType = "state") {
                    Box(Modifier.fillParentMaxHeight(0.7f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        LoadingIndicator()
                    }
                }
                state.items.isEmpty() -> item(key = "empty", contentType = "state") {
                    InamiEmptyState(
                        message = "No downloads yet",
                        icon = Icons.Rounded.CloudDownload,
                        hint = "Download a song from search, a playlist or the player. It shows up here while it saves.",
                        compact = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 64.dp)
                            .animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = motion.fastEffects()),
                    )
                }
                else -> groups.forEach { group ->
                    downloadGroup(
                        group = group,
                        motion = motion,
                        actions = actions,
                        canRetryAll = counts.failed > 1,
                        canResumeAll = counts.active > 0 && counts.paused > 1,
                        expanded = group.section in expanded,
                        onExpandedChange = { open -> expanded = if (open) expanded + group.section else expanded - group.section },
                    )
                }
            }
        }
    }
}

private fun LazyListScope.downloadGroup(
    group: DownloadGroup,
    motion: InamiMotion,
    actions: DownloadsActions,
    canRetryAll: Boolean,
    /** Only while others still download; else the card on top resumes them. */
    canResumeAll: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
) {
    val section = group.section
    item(key = "header_${section.name}", contentType = "header") {
        SegmentedListHeader(
            text = if (group.total > 1) "${section.title} · ${group.total}" else section.title,
            modifier = Modifier
                .animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = motion.fastEffects()),
        ) {
            when {
                section == DownloadSection.ATTENTION && canRetryAll -> GroupAction("Retry all", actions.onRetryFailed)
                section == DownloadSection.PAUSED && canResumeAll -> GroupAction("Resume all", actions.onResumeAll)
            }
        }
    }
    itemsIndexed(group.items, key = { _, item -> item.id }, contentType = { _, _ -> "download" }) { index, item ->
        DownloadRow(
            item = item,
            index = index,
            count = group.items.size,
            waitingForWifi = item.waitsForWifi,
            onCancel = { actions.onCancel(item.id) },
            onRetry = { actions.onRetry(item.id) },
            onPause = { actions.onPause(item.id) },
            onResume = { actions.onResume(item.id) },
            onRecoverPermission = { actions.onRecoverPermission(item.id) },
            modifier = Modifier
                .padding(bottom = SegmentedListDefaults.Gap)
                .animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = motion.fastEffects()),
        )
    }
    if (group.hidden > 0 || expanded && group.total > GROUP_PREVIEW + 1) {
        item(key = "more_${section.name}", contentType = "more") {
            Box(
                Modifier
                    .fillMaxWidth()
                    .animateItem(fadeInSpec = motion.effects(), placementSpec = motion.spatial(), fadeOutSpec = motion.fastEffects()),
                contentAlignment = Alignment.Center,
            ) {
                GroupAction(if (group.hidden > 0) "Show ${group.hidden} more" else "Show less") { onExpandedChange(group.hidden > 0) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GroupAction(label: String, onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    TextButton(onClick = { haptic.quickClick(); onClick() }, shapes = ButtonDefaults.shapes()) { Text(label) }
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

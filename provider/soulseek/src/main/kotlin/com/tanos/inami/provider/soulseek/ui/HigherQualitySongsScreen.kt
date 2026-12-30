package com.tanos.inami.provider.soulseek.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.LibraryUpgradeBlocker
import com.tanos.inami.data.LibraryUpgradeItem
import com.tanos.inami.data.LibraryUpgradePhase
import com.tanos.inami.data.LibraryUpgradeStatus
import com.tanos.inami.data.LibraryUpgradeSummary
import com.tanos.inami.data.audioFormat
import com.tanos.inami.data.audioFormatLabel
import com.tanos.inami.data.isUpgradable
import com.tanos.inami.data.isWorking
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.InamiArtworkShapes
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.SegmentedListHeader
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.provider.ui.ProviderSettingsSection

private val ContentMaxWidth = 720.dp
private val HeroShape: Shape
    @Composable get() = cardShapes.extraLargeIncreased
private val CardShape: Shape
    @Composable get() = cardShapes.extraLarge
private val ArtworkShape: Shape
    @Composable get() = InamiArtworkShapes.thumbnail

@Composable
fun HigherQualitySongsScreen(
    onNavigateUp: () -> Unit,
    onOpenSettingsCategory: (ProviderSettingsSection) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HigherQualitySongsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listState = rememberLazyListState()
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex < 2 } }

    var wasRunning by remember { mutableStateOf(false) }
    LaunchedEffect(state.running) {
        if (wasRunning && !state.running && (state.upgrade.lastRun?.upgraded ?: 0) > 0) haptic.successPulse()
        wasRunning = state.running
    }

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Higher quality", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                subtitle = { Text("Swap lossy songs for lossless copies", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    InamiTooltip("Back") {
                        IconButton(onClick = onNavigateUp, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    InamiTooltip("Scan again") {
                        IconButton(
                            onClick = {
                                haptic.quickClick()
                                viewModel.scan()
                            },
                            enabled = !state.running && state.upgrade.phase != LibraryUpgradePhase.SCANNING,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Scan again")
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = state.canStart,
                enter = scaleIn(InamiMotion.current.spatial()) + fadeIn(InamiMotion.current.effects()),
                exit = scaleOut(InamiMotion.current.fastSpatial()) + fadeOut(InamiMotion.current.fastEffects()),
            ) {
                ExtendedFloatingActionButton(
                    onClick = {
                        haptic.quickClick()
                        viewModel.start()
                    },
                    expanded = fabExpanded,
                    icon = { Icon(Icons.Filled.HighQuality, contentDescription = null) },
                    text = { Text(if (state.selectedCount == 1) "Upgrade 1 song" else "Upgrade ${state.selectedCount} songs") },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = ContentMaxWidth),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
            ) {
                item(key = "hero", contentType = "hero") {
                    UpgradeHero(
                        state = state,
                        onScan = viewModel::scan,
                        onCancel = viewModel::cancel,
                        modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                    )
                }
                val blocker = state.blocker
                if (blocker != null && !state.running && state.pendingCount > 0) {
                    item(key = "blocker", contentType = "card") {
                        BlockerCard(
                            blocker = blocker,
                            onUseMobileData = viewModel::useMobileData,
                            onOpenSettingsCategory = onOpenSettingsCategory,
                            modifier = Modifier
                                .padding(top = 12.dp)
                                .animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                        )
                    }
                }
                state.upgrade.lastRun?.let { run ->
                    item(key = "summary", contentType = "card") {
                        RunSummaryCard(
                            summary = run,
                            onRetryIssues = viewModel::retryIssues,
                            onDismiss = viewModel::dismissSummary,
                            retryEnabled = state.blocker == null,
                            modifier = Modifier
                                .padding(top = 12.dp)
                                .animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                        )
                    }
                }
                state.upgrade.scanError?.let { error ->
                    item(key = "scan-error", contentType = "card") {
                        NoticeCard(
                            icon = Icons.Filled.ErrorOutline,
                            title = "Scan failed",
                            body = error,
                            container = MaterialTheme.colorScheme.errorContainer,
                            content = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .padding(top = 12.dp)
                                .animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                        )
                    }
                }
                if (state.upgrade.items.isNotEmpty()) {
                    item(key = "filters", contentType = "filters") {
                        FilterRow(
                            selected = state.filter,
                            counts = state.counts,
                            onSelect = {
                                haptic.quickClick()
                                viewModel.setFilter(it)
                            },
                            modifier = Modifier.padding(top = SegmentedListDefaults.SectionSpacing),
                        )
                    }
                    item(key = "selection", contentType = "header") {
                        SegmentedListHeader(
                            text = if (state.running) {
                                "Upgrading ${state.upgrade.runDone + 1} of ${state.upgrade.runTotal}"
                            } else {
                                "${state.selectedCount} of ${state.counts[UpgradeFilter.ALL] ?: 0} selected"
                            },
                        ) {
                            val allSelected = state.selectedCount > 0 &&
                                state.selectedCount == state.upgrade.items.count { it.status.isUpgradable }
                            TextButton(
                                onClick = {
                                    haptic.quickClick()
                                    if (allSelected) viewModel.clearSelection() else viewModel.selectAll()
                                },
                                enabled = !state.running && state.upgrade.items.any { it.status.isUpgradable },
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(if (allSelected) "Clear" else "Select all")
                            }
                        }
                    }
                    if (state.visible.isEmpty()) {
                        item(key = "filter-empty", contentType = "empty") {
                            Text(
                                text = "Nothing in ${state.filter.label.lowercase()} right now.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 24.dp)
                                    .animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                            )
                        }
                    }
                    itemsIndexed(
                        items = state.visible,
                        key = { _, item -> item.song.id },
                        contentType = { _, _ -> "song" },
                    ) { index, item ->
                        UpgradeSongRow(
                            item = item,
                            index = index,
                            count = state.visible.size,
                            selected = item.song.id in state.upgrade.selectedIds,
                            current = item.song.id == state.upgrade.currentId,
                            locked = state.running,
                            onToggle = {
                                haptic.toggleSwitch()
                                viewModel.toggle(item.song.id)
                            },
                            onDismiss = {
                                haptic.quickClick()
                                viewModel.dismiss(item.song.id)
                            },
                            modifier = Modifier.animateItem(fadeInSpec = InamiMotion.current.effects(), placementSpec = InamiMotion.current.spatial(), fadeOutSpec = InamiMotion.current.effects()),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpgradeHero(
    state: HigherQualityUiState,
    onScan: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val phase = state.upgrade.phase
    val heroKey = when {
        phase == LibraryUpgradePhase.IDLE -> HeroMode.IDLE
        phase == LibraryUpgradePhase.SCANNING -> HeroMode.SCANNING
        state.running -> HeroMode.RUNNING
        state.pendingCount == 0 -> HeroMode.CLEAN
        else -> HeroMode.READY
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = HeroShape,
        color = if (heroKey == HeroMode.CLEAN) {
            MaterialTheme.colorScheme.tertiaryContainer
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        contentColor = if (heroKey == HeroMode.CLEAN) {
            MaterialTheme.colorScheme.onTertiaryContainer
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        },
    ) {
        AnimatedContent(
            targetState = heroKey,
            transitionSpec = {
                (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.96f)) togetherWith
                    fadeOut(motion.fastEffects())
            },
            contentAlignment = Alignment.TopStart,
            label = "upgradeHero",
        ) { mode ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (mode) {
                    HeroMode.IDLE -> HeroIntro(onScan)
                    HeroMode.SCANNING -> HeroScanning()
                    HeroMode.READY -> HeroReady(state)
                    HeroMode.CLEAN -> HeroClean(state.upgrade.librarySize)
                    HeroMode.RUNNING -> HeroRunning(state, onCancel)
                }
            }
        }
    }
}

private enum class HeroMode { IDLE, SCANNING, READY, CLEAN, RUNNING }

@Composable
private fun HeroIntro(onScan: () -> Unit) {
    HeroBadge(icon = Icons.Filled.GraphicEq)
    Text("Find songs that could sound better", style = MaterialTheme.typography.headlineSmallEmphasized)
    Text(
        "Inami checks every local file and lists the lossy ones. Each upgrade downloads a lossless copy, " +
            "re-tags it and moves the original to the recycling bin.",
        style = MaterialTheme.typography.bodyMedium,
    )
    Button(onClick = onScan, shapes = ButtonDefaults.shapes()) {
        Text("Scan library")
    }
}

@Composable
private fun HeroScanning() {
    ContainedLoadingIndicator(modifier = Modifier.size(72.dp))
    Text("Scanning your library", style = MaterialTheme.typography.headlineSmallEmphasized)
    Text("Checking formats and bitrates…", style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun HeroReady(state: HigherQualityUiState) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        HeroBadge(icon = Icons.Filled.HighQuality)
        Column {
            Text(
                text = state.pendingCount.toString(),
                style = MaterialTheme.typography.displayMediumEmphasized.tabularFigures(),
            )
            Text(
                text = if (state.pendingCount == 1) "song could sound better" else "songs could sound better",
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
    Text(
        "Out of ${state.upgrade.librarySize} local songs. Lossless copies come from Soulseek and are only kept " +
            "when their length matches the original.",
        style = MaterialTheme.typography.bodyMedium,
    )
    if (state.formats.isNotEmpty()) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.formats.take(MAX_FORMAT_PILLS).forEach { share ->
                FormatPill(share)
            }
        }
    }
}

@Composable
private fun HeroClean(librarySize: Int) {
    HeroBadge(icon = Icons.Filled.Done, shape = HeroBadgeShape.SUNNY)
    Text("Everything sounds its best", style = MaterialTheme.typography.headlineSmallEmphasized)
    Text(
        if (librarySize == 0) "No local songs to check yet." else "All $librarySize local songs are already lossless.",
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun HeroRunning(state: HigherQualityUiState, onCancel: () -> Unit) {
    val motion = InamiMotion.current
    val upgrade = state.upgrade
    val target = if (upgrade.runTotal == 0) 0f else upgrade.runDone.toFloat() / upgrade.runTotal
    val progress by animateFloatAsState(target, motion.slowSpatial(), label = "upgradeProgress")
    val cancelling = upgrade.phase == LibraryUpgradePhase.CANCELLING
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            CircularWavyProgressIndicator(
                progress = { progress },
                modifier = Modifier.size(88.dp),
            )
            Text(
                "${upgrade.runDone}/${upgrade.runTotal}",
                style = MaterialTheme.typography.titleMediumEmphasized.tabularFigures(),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = if (cancelling) "Stopping…" else state.current?.song?.title ?: "Preparing…",
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            state.current?.takeUnless { cancelling }?.let { item ->
                Text(
                    text = item.status.describe(item),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    Text(
        "You can leave this screen. Upgrades keep going in the background while Inami is open.",
        style = MaterialTheme.typography.bodySmall,
    )
    FilledTonalButton(
        onClick = onCancel,
        enabled = !cancelling,
        shapes = ButtonDefaults.shapes(),
    ) {
        Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
        Text(if (cancelling) "Stopping" else "Stop")
    }
}

private enum class HeroBadgeShape { COOKIE, SUNNY }

@Composable
private fun HeroBadge(icon: ImageVector, shape: HeroBadgeShape = HeroBadgeShape.COOKIE) {
    val polygon = when (shape) {
        HeroBadgeShape.COOKIE -> MaterialShapes.Cookie9Sided
        HeroBadgeShape.SUNNY -> MaterialShapes.Sunny
    }
    Box(
        modifier = Modifier
            .size(72.dp)
            .background(MaterialTheme.colorScheme.primary, polygon.toShape()),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(32.dp))
    }
}

@Composable
private fun FormatPill(share: FormatShare) {
    Surface(
        shape = badgeShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(share.format, style = MaterialTheme.typography.labelLargeEmphasized)
            Text(
                share.count.toString(),
                style = MaterialTheme.typography.labelLarge.tabularFigures(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BlockerCard(
    blocker: LibraryUpgradeBlocker,
    onOpenSettingsCategory: (ProviderSettingsSection) -> Unit,
    onUseMobileData: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val (icon, title, body) = when (blocker) {
        LibraryUpgradeBlocker.SOULSEEK_DISABLED -> Triple(
            Icons.Filled.CloudOff,
            "Turn on Soulseek",
            "Lossless copies are downloaded from Soulseek.",
        )
        LibraryUpgradeBlocker.SOULSEEK_SIGNED_OUT -> Triple(
            Icons.AutoMirrored.Filled.Login,
            "Sign in to Soulseek",
            "Lossless copies come from there, and that needs an account.",
        )
        LibraryUpgradeBlocker.SHARING_OFF -> Triple(
            Icons.Filled.Lock,
            "Soulseek is locked",
            "It works because everyone gives back, and your sharing is off.",
        )
        LibraryUpgradeBlocker.WAITS_FOR_WIFI -> Triple(
            Icons.Filled.Wifi,
            "Waiting for Wi-Fi",
            "Downloads run on Wi-Fi only. You can use mobile data this time.",
        )
        LibraryUpgradeBlocker.NO_DOWNLOAD_FOLDER -> Triple(
            Icons.Filled.FolderOpen,
            "Choose a download folder",
            "Upgraded songs are saved to your download folder. Pick one Inami can write to, under Downloads.",
        )
    }
    NoticeCard(
        icon = icon,
        title = title,
        body = body,
        container = MaterialTheme.colorScheme.secondaryContainer,
        content = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier,
    ) {
        Button(
            onClick = {
                haptic.quickClick()
                when (blocker) {
                    LibraryUpgradeBlocker.WAITS_FOR_WIFI -> onUseMobileData()
                    LibraryUpgradeBlocker.NO_DOWNLOAD_FOLDER -> onOpenSettingsCategory(ProviderSettingsSection.DOWNLOADS)
                    else -> onOpenSettingsCategory(ProviderSettingsSection.SOULSEEK)
                }
            },
            shapes = ButtonDefaults.shapes(),
        ) {
            Text(
                when (blocker) {
                    LibraryUpgradeBlocker.WAITS_FOR_WIFI -> "Use mobile data"
                    LibraryUpgradeBlocker.NO_DOWNLOAD_FOLDER -> "Open Downloads"
                    else -> "Open Soulseek"
                },
            )
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
        }
    }
}

@Composable
private fun RunSummaryCard(
    summary: LibraryUpgradeSummary,
    onRetryIssues: () -> Unit,
    onDismiss: () -> Unit,
    retryEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val issues = summary.notFound + summary.failed
    val title = when {
        summary.cancelled -> "Upgrade stopped"
        issues == 0 && summary.upgraded > 0 -> "All done"
        else -> "Upgrade finished"
    }
    val body = buildList {
        if (summary.upgraded > 0) add("${summary.upgraded} upgraded")
        if (summary.notFound > 0) add("${summary.notFound} without a lossless match")
        if (summary.failed > 0) add("${summary.failed} failed")
    }.joinToString(" · ").ifBlank { "No songs were changed." }
    NoticeCard(
        icon = if (issues == 0 && !summary.cancelled) Icons.Filled.CheckCircle else Icons.Filled.HighQuality,
        title = title,
        body = body,
        container = MaterialTheme.colorScheme.tertiaryContainer,
        content = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = modifier,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (issues > 0) {
                Button(
                    onClick = {
                        haptic.quickClick()
                        onRetryIssues()
                    },
                    enabled = retryEnabled,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(if (issues == 1) "Retry 1 song" else "Retry $issues songs")
                }
            }
            TextButton(
                onClick = {
                    haptic.quickClick()
                    onDismiss()
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("Dismiss")
            }
        }
    }
}

@Composable
private fun NoticeCard(
    icon: ImageVector,
    title: String,
    body: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    actions: (@Composable () -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape,
        color = container,
        contentColor = content,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(content.copy(alpha = 0.12f), MaterialShapes.Cookie4Sided.toShape()),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(body, style = MaterialTheme.typography.bodyMedium)
                }
            }
            actions?.invoke()
        }
    }
}

@Composable
private fun FilterRow(
    selected: UpgradeFilter,
    counts: Map<UpgradeFilter, Int>,
    onSelect: (UpgradeFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        UpgradeFilter.entries.forEach { option ->
            val count = counts[option] ?: 0
            if (option != UpgradeFilter.ALL && count == 0 && option != selected) return@forEach
            FilterChip(
                selected = option == selected,
                onClick = { if (option != selected) onSelect(option) },
                label = { Text("${option.label} · $count") },
                leadingIcon = if (option == selected) {
                    { Icon(Icons.Filled.Done, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
private fun UpgradeSongRow(
    item: LibraryUpgradeItem,
    index: Int,
    count: Int,
    selected: Boolean,
    current: Boolean,
    locked: Boolean,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val status = item.status
    val selectable = status.isUpgradable && !locked
    val container = when {
        current -> MaterialTheme.colorScheme.secondaryContainer
        status is LibraryUpgradeStatus.Upgraded -> MaterialTheme.colorScheme.surfaceContainerLow
        selected && status.isUpgradable -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    SegmentedListItem(
        index = index,
        count = count,
        modifier = modifier.semantics(mergeDescendants = true) {},
        onClick = if (selectable) onToggle else null,
        onClickLabel = if (selected) "Deselect" else "Select",
        containerColor = container,
    ) {
        ArtworkImage(
            model = (status as? LibraryUpgradeStatus.Upgraded)?.replacement?.artworkUri ?: item.song.artworkUri,
            contentDescription = null,
            shape = ArtworkShape,
            modifier = Modifier.size(56.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                item.song.title,
                style = if (current) MaterialTheme.typography.bodyLargeEmphasized else MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                item.song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            StatusLine(item)
        }
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            when {
                status.isWorking -> LoadingIndicator(Modifier.size(40.dp))
                status is LibraryUpgradeStatus.Upgraded -> Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = "Upgraded",
                    tint = MaterialTheme.colorScheme.tertiary,
                )
                status is LibraryUpgradeStatus.NotFound || status is LibraryUpgradeStatus.Failed ->
                    if (locked) {
                        Icon(
                            if (status is LibraryUpgradeStatus.NotFound) Icons.Filled.SearchOff else Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        InamiTooltip("Keep current file and hide") {
                            IconButton(onClick = onDismiss, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Filled.Close, contentDescription = "Keep current file and hide")
                            }
                        }
                    }
                else -> Checkbox(checked = selected, onCheckedChange = null, enabled = selectable)
            }
        }
        if (status is LibraryUpgradeStatus.NotFound || status is LibraryUpgradeStatus.Failed) {
            if (!locked) {
                Checkbox(checked = selected, onCheckedChange = null)
            }
        }
    }
}

@Composable
private fun StatusLine(item: LibraryUpgradeItem) {
    val status = item.status
    val color = when (status) {
        is LibraryUpgradeStatus.Failed -> MaterialTheme.colorScheme.error
        is LibraryUpgradeStatus.Upgraded -> MaterialTheme.colorScheme.tertiary
        is LibraryUpgradeStatus.Waiting -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.primary
    }
    Text(
        text = status.describe(item),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = if (status is LibraryUpgradeStatus.Waiting) FontWeight.Normal else FontWeight.Medium,
        color = color,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

private fun LibraryUpgradeStatus.describe(item: LibraryUpgradeItem): String = when (this) {
    LibraryUpgradeStatus.Waiting -> item.song.audioFormatLabel()
    LibraryUpgradeStatus.Searching -> "Searching Soulseek…"
    is LibraryUpgradeStatus.Downloading -> if (attempts > 1) {
        "Downloading from $peer · try $attempt of $attempts"
    } else {
        "Downloading from $peer"
    }
    LibraryUpgradeStatus.Indexing -> "Adding to your library…"
    LibraryUpgradeStatus.Enriching -> "Restoring tags and artwork…"
    is LibraryUpgradeStatus.Upgraded -> buildString {
        append(item.song.audioFormat()).append(" → ").append(replacement.audioFormatLabel())
        if (!originalRecycled) append(" · original kept")
    }
    LibraryUpgradeStatus.NotFound -> "No matching lossless copy found"
    is LibraryUpgradeStatus.Failed -> reason
}

private const val MAX_FORMAT_PILLS = 6

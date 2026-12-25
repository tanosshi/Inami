package com.tanos.inami.feature.shell.storage

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.designsystem.component.predictiveBack
import com.tanos.inami.designsystem.component.rememberPredictiveBack
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.feature.shell.LocalOverlayBottomClearance
import com.tanos.inami.feature.shell.settings.RecyclingBinSettingsBlock
import com.tanos.inami.model.CacheLimits
import com.tanos.inami.model.CleanRisk
import com.tanos.inami.model.CleanableItem
import com.tanos.inami.model.InamiFootprint
import com.tanos.inami.model.MusicFootprint
import com.tanos.inami.model.StorageCleanTarget
import com.tanos.inami.model.StorageSnapshot

@Composable
fun StorageRoute(
    onNavigateUp: (() -> Unit)?,
    onOpenRecyclingBin: () -> Unit,
    viewModel: StorageViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val binEnabled by viewModel.recycleBinEnabled.collectAsStateWithLifecycle()
    val cacheLimits by viewModel.cacheLimits.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val text = when (message) {
                is StorageMessage.Freed -> {
                    haptic.raindropSplashClean()
                    if (message.bytes > 0L) "Freed ${formatBytes(context, message.bytes)}" else "Cleaned"
                }
                is StorageMessage.Kept -> {
                    haptic.successPulse()
                    "Keeping ${songCount(message.count)}. They won't show up here again."
                }
                is StorageMessage.Recycled -> {
                    haptic.successPulse()
                    "Moved ${songCount(message.count)} to the recycling bin"
                }
                is StorageMessage.Deleted -> if (message.failed > 0) {
                    haptic.elasticBounce()
                    "Deleted ${message.count}, couldn't delete ${message.failed}"
                } else {
                    haptic.successPulse()
                    "Deleted ${songCount(message.count)} from the device"
                }
                StorageMessage.DeleteDeclined -> "Nothing was deleted"
                StorageMessage.Failed -> {
                    haptic.elasticBounce()
                    "That didn't work. Try again in a moment."
                }
            }
            snackbar.showSnackbar(text)
        }
    }
    val backPreview = rememberPredictiveBack(enabled = onNavigateUp != null) { onNavigateUp?.invoke() }
    Box(Modifier.predictiveBack(backPreview)) {
        StorageScreen(
            state = state,
            binEnabled = binEnabled,
            cacheLimits = cacheLimits,
            snackbar = snackbar,
            onNavigateUp = onNavigateUp,
            onOpenRecyclingBin = onOpenRecyclingBin,
            viewModel = viewModel,
        )
    }
}

@Composable
private fun StorageScreen(
    state: StorageUiState,
    binEnabled: Boolean,
    cacheLimits: CacheLimits?,
    snackbar: SnackbarHostState,
    onNavigateUp: (() -> Unit)?,
    onOpenRecyclingBin: () -> Unit,
    viewModel: StorageViewModel,
) {
    val haptic = LocalHapticController.current
    var confirmTargets by remember { mutableStateOf<Set<StorageCleanTarget>?>(null) }
    var confirmEmptyBin by rememberSaveable { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<ForgottenAction?>(null) }
    val snapshot = state.snapshot
    val safeItems = remember(snapshot) { snapshot?.inami?.cleanable.orEmpty().filter { it.target.risk == CleanRisk.SAFE && !it.isEmpty() } }
    val bottomClearance = LocalOverlayBottomClearance.current
    val selectionVisible = state.forgotten.selected.isNotEmpty()

    Scaffold(
        topBar = {
            InamiTopBar(
                title = "Storage",
                onNavigateUp = onNavigateUp,
                actions = {
                    InamiTooltip("Measure again") {
                        IconButton(
                            onClick = { haptic.quickClick(); viewModel.refresh() },
                            enabled = !state.measuring,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Measure again")
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = bottomClearance)) },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            val horizontal = if (maxWidth >= 840.dp) 32.dp else 16.dp
            val listState = rememberLazyListState()
            val navigationBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().widthIn(max = 840.dp).scrollTopFade(listState),
                contentPadding = PaddingValues(
                    start = horizontal,
                    end = horizontal,
                    top = 8.dp,
                    bottom = bottomClearance + navigationBottom + if (selectionVisible) 112.dp else 32.dp,
                ),
            ) {
                item(key = "hero") {
                    Box(Modifier.padding(bottom = SectionGap)) {
                        StorageHero(
                            snapshot = snapshot,
                            measuring = state.measuring,
                            failed = state.measureError,
                            safeItems = safeItems,
                            cleaning = state.cleaning.isNotEmpty(),
                            onQuickClean = { confirmTargets = safeItems.mapTo(LinkedHashSet()) { it.target } },
                            onRetry = viewModel::refresh,
                        )
                    }
                }
                if (snapshot != null) {
                    item(key = "clean") {
                        Box(Modifier.padding(bottom = SectionGap)) {
                            CleanUpCard(
                                items = snapshot.inami.cleanable,
                                cleaning = state.cleaning,
                                onClean = { confirmTargets = setOf(it) },
                            )
                        }
                    }
                    item(key = "limits") {
                        Box(Modifier.padding(bottom = SectionGap)) { CacheLimitsBlock(cacheLimits, viewModel::setCacheLimits) }
                    }
                    item(key = "footprint") { Box(Modifier.padding(bottom = SectionGap)) { FootprintCard(snapshot.inami) } }
                    item(key = "music") {
                        Box(Modifier.padding(bottom = SectionGap)) {
                            MusicCard(
                                music = snapshot.music,
                                binEnabled = binEnabled,
                                onEmptyBin = { confirmEmptyBin = true },
                            )
                        }
                    }
                }
                item(key = "recyclingBin") {
                    Box(Modifier.padding(bottom = SectionGap)) {
                        RecyclingBinSettingsBlock(onOpenRecyclingBin = onOpenRecyclingBin)
                    }
                }
                forgottenTracksItems(
                    state = state.forgotten,
                    onWindow = viewModel::setWindow,
                    onSort = viewModel::setSort,
                    onIncludePlaylists = viewModel::setIncludePlaylistTracks,
                    onOnlyDownloaded = viewModel::setOnlyDownloaded,
                    onToggle = viewModel::toggleSelected,
                    onSelectAll = viewModel::selectAll,
                    onClearSelection = viewModel::clearSelection,
                    onResetKept = viewModel::resetKept,
                    onRetry = viewModel::refresh,
                )
            }
            ForgottenSelectionBar(
                visible = selectionVisible,
                state = state.forgotten,
                binEnabled = binEnabled,
                onKeep = viewModel::keepSelected,
                onRecycle = { pendingAction = ForgottenAction.RECYCLE },
                onDelete = { pendingAction = ForgottenAction.DELETE },
                onClear = viewModel::clearSelection,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomClearance + navigationBottom + 16.dp, start = 16.dp, end = 16.dp),
            )
        }
    }

    confirmTargets?.let { targets ->
        val items = snapshot?.inami?.cleanable.orEmpty().filter { it.target in targets }
        CleanConfirmDialog(
            items = items,
            onConfirm = {
                confirmTargets = null
                viewModel.clean(targets)
            },
            onDismiss = { confirmTargets = null },
        )
    }
    if (confirmEmptyBin && snapshot != null) {
        EmptyBinDialog(
            music = snapshot.music,
            onConfirm = {
                confirmEmptyBin = false
                viewModel.emptyRecyclingBin()
            },
            onDismiss = { confirmEmptyBin = false },
        )
    }
    pendingAction?.let { action ->
        ForgottenActionDialog(
            action = action,
            state = state.forgotten,
            binEnabled = binEnabled,
            onConfirm = {
                pendingAction = null
                when (action) {
                    ForgottenAction.RECYCLE -> viewModel.recycleSelected(binEnabled)
                    ForgottenAction.DELETE -> viewModel.deleteSelected()
                }
            },
            onDismiss = { pendingAction = null },
        )
    }
}

internal fun CleanableItem.isEmpty(): Boolean = bytes?.let { it <= 0L } ?: ((entries ?: 0) <= 0)

@Composable
private fun StorageHero(
    snapshot: StorageSnapshot?,
    measuring: Boolean,
    failed: Boolean,
    safeItems: List<CleanableItem>,
    cleaning: Boolean,
    onQuickClean: () -> Unit,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val inamiBytes = snapshot?.inami?.totalBytes ?: 0L
    val musicBytes = snapshot?.music?.bytes ?: 0L
    val device = snapshot?.device
    val safeBytes = safeItems.sumOf { it.bytes ?: 0L }

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                MorphingShapeBadge(
                    from = MaterialShapes.Cookie9Sided,
                    to = MaterialShapes.SoftBurst,
                    morphed = measuring || cleaning,
                    color = colors.primary,
                    rotation = if (device != null && device.usedBytes > 0L) 360f * inamiBytes / device.usedBytes else 0f,
                    modifier = Modifier.size(76.dp),
                ) {
                    if (measuring && snapshot == null) {
                        LoadingIndicator(Modifier.size(40.dp), color = colors.onPrimary)
                    } else {
                        Icon(Icons.Filled.Storage, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(32.dp))
                    }
                }
                Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
                    Text("Inami uses", style = MaterialTheme.typography.labelLarge)
                    AnimatedContent(
                        targetState = when {
                            snapshot != null -> formatBytes(context, inamiBytes)
                            failed -> "Unknown"
                            else -> "Measuring"
                        },
                        transitionSpec = {
                            (fadeIn(motion.effects()) + slideInVertically(motion.spatial()) { it / 3 }) togetherWith
                                (fadeOut(motion.fastEffects()) + slideOutVertically(motion.fastSpatial()) { -it / 3 })
                        },
                        label = "inamiFootprint",
                    ) { value ->
                        Text(value, style = MaterialTheme.typography.displaySmallEmphasized.tabularFigures(), maxLines = 1)
                    }
                    if (device != null) {
                        Text(
                            "Music ${formatBytes(context, musicBytes)} · ${formatBytes(context, device.freeBytes)} free of " +
                                formatBytes(context, device.totalBytes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                    }
                }
            }

            if (device != null && device.totalBytes > 0L) {
                val total = device.totalBytes.toFloat()
                val others = (device.usedBytes - inamiBytes - musicBytes).coerceAtLeast(0L)
                StackedBar(
                    segments = listOf(
                        BarSegment(inamiBytes / total, colors.tertiary, "Inami"),
                        BarSegment(musicBytes / total, colors.primary, "Music"),
                        BarSegment(others / total, colors.secondary.copy(alpha = 0.55f), "Other apps"),
                    ),
                    track = colors.onPrimaryContainer.copy(alpha = 0.12f),
                    height = 24.dp,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LegendDot(colors.tertiary, "Inami", formatBytes(context, inamiBytes))
                    LegendDot(colors.primary, "Music", formatBytes(context, musicBytes))
                    LegendDot(colors.secondary.copy(alpha = 0.55f), "Other apps", formatBytes(context, others))
                    LegendDot(colors.onPrimaryContainer.copy(alpha = 0.2f), "Free", formatBytes(context, device.freeBytes))
                }
                if (device.freeBytes < LOW_SPACE_BYTES) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = colors.error, modifier = Modifier.size(18.dp))
                        Text(
                            "Your phone is almost full. Downloads and stream caching may fail.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.error,
                        )
                    }
                }
            }

            when {
                failed && snapshot == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Couldn't measure storage.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { haptic.quickClick(); onRetry() }, shapes = ButtonDefaults.shapes()) { Text("Try again") }
                }
                snapshot == null -> Unit
                safeBytes > 0L -> Button(
                    onClick = { haptic.quickClick(); onQuickClean() },
                    enabled = !cleaning,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    if (cleaning) {
                        LoadingIndicator(Modifier.size(24.dp), color = colors.onPrimary)
                    } else {
                        Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    }
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(
                        if (cleaning) "Cleaning" else "Free up ${formatBytes(context, safeBytes)} safely",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text("Caches are tidy. Nothing safe left to clear.", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun CleanUpCard(
    items: List<CleanableItem>,
    cleaning: Set<StorageCleanTarget>,
    onClean: (StorageCleanTarget) -> Unit,
) {
    SectionCard(
        title = "Clean up",
        subtitle = "Each one tells you what happens before anything is deleted",
        icon = Icons.Filled.CleaningServices,
        iconShape = MaterialShapes.Sunny.toShape(),
        iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        items.forEach { item ->
            CleanRow(item = item, cleaning = item.target in cleaning, busy = cleaning.isNotEmpty(), onClean = { onClean(item.target) })
        }
    }
}

@Composable
private fun CleanRow(item: CleanableItem, cleaning: Boolean, busy: Boolean, onClean: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val empty = item.isEmpty()
    val (tile, tint) = when (item.target.risk) {
        CleanRisk.SAFE -> colors.secondaryContainer to colors.onSecondaryContainer
        CleanRisk.CAUTION -> colors.tertiaryContainer to colors.onTertiaryContainer
        CleanRisk.DESTRUCTIVE -> colors.errorContainer to colors.onErrorContainer
    }
    val amount = when {
        empty -> "Nothing to clean"
        else -> item.bytes?.let { formatBytes(context, it) } ?: "%,d entries".format(item.entries ?: 0)
    }
    Surface(shape = SectionTileShape, color = colors.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(40.dp).background(tile, CircleShape), contentAlignment = Alignment.Center) {
                Icon(item.target.icon(), contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        item.target.label(),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    RiskChip(item.target.risk)
                }
                Text(
                    amount,
                    style = MaterialTheme.typography.bodySmall.tabularFigures(),
                    color = colors.onSurfaceVariant,
                )
            }
            if (cleaning) {
                LoadingIndicator(Modifier.size(40.dp))
            } else {
                FilledTonalButton(
                    onClick = { haptic.quickClick(); onClean() },
                    enabled = !empty && !busy,
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Clean") }
            }
        }
    }
}

@Composable
private fun FootprintCard(inami: InamiFootprint) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    var showAll by rememberSaveable { mutableStateOf(false) }
    val visible = inami.areas.filter { it.bytes > 0L }
    val shown = if (showAll) visible else visible.take(COLLAPSED_AREAS)
    val largest = visible.maxOfOrNull { it.bytes }?.coerceAtLeast(1L) ?: 1L
    SectionCard(
        title = "What Inami keeps",
        subtitle = if (inami.systemMeasured) "Measured by Android" else "Estimated from Inami's folders",
        icon = Icons.Filled.Inventory2,
        iconShape = MaterialShapes.Clover4Leaf.toShape(),
    ) {
        shown.forEach { usage ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.size(36.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, SectionTileShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(usage.area.icon(), contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(usage.area.label(), style = MaterialTheme.typography.titleSmall)
                        Text(
                            usage.area.description(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(formatBytes(context, usage.bytes), style = MaterialTheme.typography.labelLarge.tabularFigures())
                }
                ProportionBar(
                    fraction = usage.bytes.toFloat() / largest,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(start = 48.dp),
                )
            }
        }
        if (visible.size > COLLAPSED_AREAS) {
            TextButton(
                onClick = { haptic.sectionOpen(); showAll = !showAll },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.align(Alignment.End),
            ) { Text(if (showAll) "Show less" else "Show all ${visible.size}") }
        }
    }
}

@Composable
private fun MusicCard(music: MusicFootprint, binEnabled: Boolean, onEmptyBin: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val hours = music.durationMs / 3_600_000L
    SectionCard(
        title = "Your music",
        subtitle = "${songCount(music.songs)} · ${if (hours > 0) "$hours hours" else "under an hour"} of listening",
        icon = Icons.Filled.LibraryMusic,
        iconShape = MaterialShapes.Pill.toShape(),
        iconContainer = colors.primaryContainer,
        iconTint = colors.onPrimaryContainer,
    ) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(
                value = formatBytes(context, music.bytes),
                label = "Music footprint",
                container = colors.primaryContainer,
                content = colors.onPrimaryContainer,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            MetricTile(
                value = formatBytes(context, music.downloadedBytes),
                label = "Downloaded by Inami",
                supporting = songCount(music.downloadedSongs),
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
        if (music.formats.isNotEmpty() && music.bytes > 0L) {
            val palette = listOf(colors.primary, colors.tertiary, colors.secondary, colors.error, colors.outline)
            val top = music.formats.take(palette.size - 1)
            val restBytes = music.formats.drop(top.size).sumOf { it.bytes }
            val segments = top.mapIndexed { index, format ->
                BarSegment(format.bytes.toFloat() / music.bytes, palette[index], mimeLabel(format.mimeType))
            } + if (restBytes > 0L) listOf(BarSegment(restBytes.toFloat() / music.bytes, palette.last(), "Other")) else emptyList()
            Text("By format", style = MaterialTheme.typography.titleSmall)
            StackedBar(segments = segments, height = 14.dp)
            top.forEachIndexed { index, format ->
                LegendDot(
                    color = palette[index],
                    label = mimeLabel(format.mimeType) + if (format.hiResSongs > 0) " · ${format.hiResSongs} hi-res" else "",
                    value = "${songCount(format.songs)} · ${formatBytes(context, format.bytes)}",
                )
            }
            if (restBytes > 0L) LegendDot(palette.last(), "Other formats", formatBytes(context, restBytes))
        }
        if (music.onlineSongs > 0) {
            Text(
                "${songCount(music.onlineSongs)} in your library stream online and take no space.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        if (music.unavailableSongs > 0) {
            Text(
                "${songCount(music.unavailableSongs)} can't be read right now, so their size isn't counted.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
            )
        }
        if (music.recycledSongs > 0) {
            Surface(shape = SectionTileShape, color = colors.errorContainer.copy(alpha = 0.5f)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = colors.onErrorContainer)
                    Column(Modifier.weight(1f)) {
                        Text("Recycling bin", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${songCount(music.recycledSongs)} still hold ${formatBytes(context, music.recycledBytes)}" +
                                if (binEnabled) "" else " from before the bin was turned off",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    OutlinedButton(
                        onClick = { haptic.quickClick(); onEmptyBin() },
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
                    ) { Text("Empty") }
                }
            }
        }
    }
}

@Composable
private fun CleanConfirmDialog(items: List<CleanableItem>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val destructive = items.any { it.target.risk == CleanRisk.DESTRUCTIVE }
    var acknowledged by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (destructive) haptic.elasticBounce() else haptic.sectionOpen() }
    val totalBytes = items.sumOf { it.bytes ?: 0L }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                if (destructive) Icons.Filled.Warning else Icons.Filled.CleaningServices,
                contentDescription = null,
                tint = if (destructive) colors.error else colors.secondary,
            )
        },
        title = {
            Text(
                when {
                    items.size == 1 -> "Clean ${items.first().target.label().lowercase()}?"
                    totalBytes > 0L -> "Free up ${formatBytes(context, totalBytes)}?"
                    else -> "Clean ${items.size} items?"
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items.forEach { item ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (items.size > 1) {
                            Text(item.target.label(), style = MaterialTheme.typography.titleSmall)
                        }
                        Text(item.target.consequence(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (destructive) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(SectionTileShape)
                            .toggleable(value = acknowledged, role = Role.Checkbox) {
                                haptic.toggleSwitch()
                                acknowledged = it
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = acknowledged, onCheckedChange = null)
                        Text("I understand this can't be undone", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { haptic.successPulse(); onConfirm() },
                enabled = !destructive || acknowledged,
                shapes = ButtonDefaults.shapes(),
                colors = if (destructive) {
                    ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError)
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) { Text(if (destructive) "Delete" else "Clean") }
        },
        dismissButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

@Composable
private fun EmptyBinDialog(music: MusicFootprint, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(Unit) { haptic.elasticBounce() }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = colors.error) },
        title = { Text("Empty the recycling bin?") },
        text = {
            Text(
                "${songCount(music.recycledSongs)} (${formatBytes(context, music.recycledBytes)}) will be deleted from " +
                    "your phone for good. Android asks you to confirm before anything goes.",
            )
        },
        confirmButton = {
            Button(
                onClick = { haptic.quickClick(); onConfirm() },
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
            ) { Text("Delete for good") }
        },
        dismissButton = {
            TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text("Keep them") }
        },
    )
}

private const val COLLAPSED_AREAS = 6
private const val LOW_SPACE_BYTES = 2L * 1024L * 1024L * 1024L

package com.tanos.inami.feature.widget.studio

import com.tanos.inami.designsystem.component.rememberFabScrollState
import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.feature.widget.data.WidgetStudioSettings
import com.tanos.inami.feature.widget.data.WidgetStudioState
import com.tanos.inami.feature.widget.data.defaultLayout
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetFamily
import com.tanos.inami.feature.widget.model.WidgetPresets
import com.tanos.inami.feature.widget.model.WidgetStyle
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun StudioHomeScreen(
    viewModel: WidgetStudioViewModel,
    studio: WidgetStudioState,
    installed: Map<Int, WidgetFamily>,
    snapshot: NowPlayingSnapshot,
    onClose: (() -> Unit)?,
) {
    val haptic = LocalHapticController.current
    val snackbar = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var showMine by rememberSaveable { mutableStateOf(true) }
    var pickBase by rememberSaveable { mutableStateOf(false) }
    val previewSnapshot = snapshot.takeIf { it.hasMedia } ?: viewModel.previewSnapshot()

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            when (message) {
                is StudioMessage.Deleted -> {
                    val result = snackbar.showSnackbar("Deleted ${message.style.displayName()}", actionLabel = "Undo", withDismissAction = true)
                    if (result == SnackbarResult.ActionPerformed) viewModel.restore(message.style.id)
                }
                is StudioMessage.PresetSaved -> snackbar.showSnackbar("Saved ${message.name}")
                is StudioMessage.Applied -> snackbar.showSnackbar("Applied ${message.name}")
                StudioMessage.PinRequested -> snackbar.showSnackbar("Confirm on your home screen to place it")
                StudioMessage.PinUnsupported -> snackbar.showSnackbar("Your launcher can't add widgets from apps. Long-press the home screen instead.")
            }
        }
    }

    val fabScroll = rememberFabScrollState()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection).nestedScroll(fabScroll),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Widgets") },
                subtitle = { Text("Design home screen players") },
                navigationIcon = {
                    if (onClose != null) InamiTooltip("Back") {
                        IconButton(onClick = onClose, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { haptic.quickClick(); pickBase = true },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("New preset") },
                expanded = fabScroll.expanded,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 120.dp)) {
            if (installed.isNotEmpty()) {
                item { StudioHeader("On your home screen") }
                items(installed.entries.sortedBy { it.key }.toList(), key = { "widget-${it.key}" }) { (appWidgetId, family) ->
                    val style = studio.instances[appWidgetId] ?: WidgetPresets.defaultFor(family.defaultLayout())
                    StyleCard(
                        style = style,
                        snapshot = previewSnapshot,
                        viewModel = viewModel,
                        target = EditTarget.Widget(appWidgetId),
                        subtitle = "${style.layout.title} · ${family.label}",
                        onClick = { viewModel.customizeWidget(appWidgetId) },
                    ) {
                        InamiTooltip("Customize") {
                            FilledTonalIconButton(onClick = { viewModel.customizeWidget(appWidgetId) }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Customize")
                            }
                        }
                    }
                }
            }

            item { StudioHeader("Add to home screen") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(WidgetFamily.entries.toList(), key = { it.name }) { family ->
                        val style = WidgetPresets.defaultFor(family.defaultLayout())
                        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
                            Column(Modifier.width(220.dp).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                WidgetPreview(style, previewSnapshot, family.typicalSize(), viewModel.artwork, Modifier.fillMaxWidth().height(110.dp))
                                Spacer(Modifier.height(10.dp))
                                Text(family.label, style = MaterialTheme.typography.titleMedium)
                                Text("${family.cellsWide}×${family.cellsHigh}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(8.dp))
                                Button(onClick = { haptic.quickClick(); viewModel.pin(family, style) }, shapes = ButtonDefaults.shapes()) {
                                    Text("Add")
                                }
                            }
                        }
                    }
                }
            }

            item {
                StudioHeader("Presets")
                InamiConnectedChoiceGroup(
                    options = listOf(true, false),
                    selected = showMine,
                    onSelect = { showMine = it },
                    label = { if (it) "Yours (${studio.presets.size})" else "Built-in" },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            val presets = if (showMine) studio.presets else WidgetPresets.all
            if (showMine && presets.isEmpty()) {
                item { EmptyNote("Presets you create show up here. Start one from any built-in look with New preset.") }
            }
            items(presets, key = { "preset-${it.id}" }) { preset ->
                val mine = !WidgetPresets.isBuiltIn(preset.id)
                StyleCard(
                    style = preset,
                    snapshot = previewSnapshot,
                    viewModel = viewModel,
                    target = null,
                    subtitle = "${preset.layout.title} · ${preset.layout.family.label}",
                    onClick = { viewModel.openPreset(preset) },
                ) {
                    InamiTooltip("Add to home screen") {
                        IconButton(onClick = { viewModel.pin(preset.layout.family, preset) }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.Widgets, contentDescription = "Add to home screen")
                        }
                    }
                    InamiTooltip("Duplicate") {
                        IconButton(onClick = { viewModel.duplicate(preset) }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate")
                        }
                    }
                    if (mine) {
                        InamiTooltip("Delete") {
                            IconButton(onClick = { haptic.quickClick(); viewModel.deletePreset(preset) }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete")
                            }
                        }
                    }
                }
            }

            if (studio.trash.isNotEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StudioHeader("Recently deleted", Modifier.weight(1f))
                        TextButton(onClick = viewModel::emptyTrash, modifier = Modifier.padding(end = 16.dp)) { Text("Empty") }
                    }
                }
                items(studio.trash, key = { "trash-${it.style.id}" }) { item ->
                    val days = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - item.deletedAt)
                    SegmentedListItem(index = 0, count = 1, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(item.style.displayName(), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                (if (item.fromWidget) "Removed widget" else "Preset") + " · " + if (days == 0L) "today" else "$days days ago",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        InamiTooltip("Restore as preset") {
                            IconButton(onClick = { viewModel.restore(item.style.id) }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.Restore, contentDescription = "Restore as preset")
                            }
                        }
                        InamiTooltip("Delete forever") {
                            IconButton(onClick = { viewModel.deleteForever(item.style.id) }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete forever")
                            }
                        }
                    }
                }
            }

            item {
                StudioHeader("Progress updates")
                InamiConnectedChoiceGroup(
                    options = WidgetStudioSettings.PROGRESS_REFRESH_OPTIONS,
                    selected = studio.settings.progressRefreshSec,
                    onSelect = viewModel::setProgressRefresh,
                    label = { if (it == 0) "Off" else "${it}s" },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
    }

    if (pickBase) {
        PresetPickerSheet(
            presets = WidgetPresets.all + studio.presets,
            onDismiss = { pickBase = false },
            onPick = { base ->
                pickBase = false
                viewModel.duplicate(base)
            },
        )
    }
}

@Composable
private fun StyleCard(
    style: WidgetStyle,
    snapshot: NowPlayingSnapshot,
    viewModel: WidgetStudioViewModel,
    target: EditTarget?,
    subtitle: String,
    onClick: () -> Unit,
    actions: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            WidgetPreview(
                style = style,
                snapshot = snapshot,
                size = viewModel.previewSize(target, style.layout.family),
                artwork = viewModel.artwork,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 6.dp)) {
                    Text(style.displayName(), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                actions()
            }
        }
    }
}

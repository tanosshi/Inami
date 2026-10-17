package com.tanos.inami.feature.widget.studio

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.SegmentedListItem
import com.tanos.inami.feature.widget.data.WidgetStudioState
import com.tanos.inami.feature.widget.glance.WidgetPanel
import com.tanos.inami.feature.widget.glance.ui.SampleSnapshot
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetLayout
import com.tanos.inami.feature.widget.model.WidgetPresets
import com.tanos.inami.feature.widget.model.WidgetStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WidgetEditorScreen(
    viewModel: WidgetStudioViewModel,
    editor: EditorState,
    studio: WidgetStudioState,
    liveSnapshot: NowPlayingSnapshot,
    onBack: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val style = editor.style
    val target = editor.target
    var tab by rememberSaveable { mutableStateOf(EditorTab.LAYOUT) }
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var renameOpen by rememberSaveable { mutableStateOf(false) }
    var saveAsOpen by rememberSaveable { mutableStateOf(false) }
    var applyOpen by rememberSaveable { mutableStateOf(false) }
    var showPanel by rememberSaveable { mutableStateOf(false) }
    val useLive = studio.settings.livePreview && liveSnapshot.hasMedia
    val snapshot = if (useLive) liveSnapshot else SampleSnapshot
    val size = viewModel.previewSize(target, style.layout.family)

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            when (target) {
                                is EditTarget.Widget -> "Home screen widget"
                                is EditTarget.Preset -> style.displayName()
                            },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                        )
                        Text(
                            if (editor.saving) "Saving…" else "All changes saved",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { haptic.quickClick(); viewModel.undo() }, enabled = editor.canUndo, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                    }
                    IconButton(onClick = { haptic.quickClick(); viewModel.redo() }, enabled = editor.canRedo, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "More")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (target is EditTarget.Preset) {
                                DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; renameOpen = true })
                                DropdownMenuItem(text = { Text("Add to home screen") }, onClick = { menuOpen = false; viewModel.pin(style.layout.family, style) })
                            } else {
                                DropdownMenuItem(text = { Text("Apply a preset") }, onClick = { menuOpen = false; applyOpen = true })
                            }
                            DropdownMenuItem(text = { Text("Save as new preset") }, onClick = { menuOpen = false; saveAsOpen = true })
                            DropdownMenuItem(text = { Text("Reset to layout defaults") }, onClick = { menuOpen = false; viewModel.resetToLayoutDefault() })
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.secondaryContainer),
                        ),
                    )
                    .heightIn(min = 140.dp)
                    .padding(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                WidgetPreview(
                    style = style,
                    snapshot = snapshot,
                    size = size,
                    artwork = viewModel.artwork,
                    panel = if (showPanel && style.layout == WidgetLayout.HISTORY) WidgetPanel.HISTORY else WidgetPanel.NONE,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = useLive,
                    onClick = { viewModel.setLivePreview(!studio.settings.livePreview) },
                    enabled = liveSnapshot.hasMedia,
                    label = { Text(if (liveSnapshot.hasMedia) "Current song" else "Nothing playing") },
                )
                if (style.layout == WidgetLayout.HISTORY) {
                    FilterChip(selected = showPanel, onClick = { showPanel = !showPanel }, label = { Text("Show panel") })
                }
            }
            PrimaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 16.dp) {
                EditorTab.entries.forEach { entry ->
                    Tab(
                        selected = tab == entry,
                        onClick = { if (tab != entry) { haptic.pillTabSwitch(); tab = entry } },
                        text = { Text(entry.label) },
                    )
                }
            }
            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "editorTab",
                modifier = Modifier.weight(1f),
            ) { current ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    EditorTabContent(current, style, viewModel::edit)
                }
            }
        }
    }

    if (renameOpen) {
        NameDialog("Rename preset", style.displayName(), "Rename", onDismiss = { renameOpen = false }) { name ->
            renameOpen = false
            viewModel.edit { it.copy(name = name) }
        }
    }
    if (saveAsOpen) {
        NameDialog("Save as preset", "${style.displayName()} copy", "Save", onDismiss = { saveAsOpen = false }) { name ->
            saveAsOpen = false
            viewModel.saveAsPreset(name)
        }
    }
    if (applyOpen && target is EditTarget.Widget) {
        PresetPickerSheet(
            presets = studio.presets + WidgetPresets.all,
            onDismiss = { applyOpen = false },
            onPick = { preset ->
                applyOpen = false
                viewModel.applyToWidget(target.appWidgetId, preset)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PresetPickerSheet(presets: List<WidgetStyle>, onDismiss: () -> Unit, onPick: (WidgetStyle) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text("Apply a preset", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
            items(presets, key = { it.id }) { preset ->
                SegmentedListItem(index = 0, count = 1, onClick = { onPick(preset) }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(preset.displayName(), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "${preset.layout.title} · ${preset.layout.family.label}" + if (WidgetPresets.isBuiltIn(preset.id)) "" else " · Yours",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Box(Modifier.height(24.dp))
    }
}

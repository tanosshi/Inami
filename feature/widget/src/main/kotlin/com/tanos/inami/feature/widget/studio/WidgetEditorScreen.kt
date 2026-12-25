package com.tanos.inami.feature.widget.studio

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.feature.widget.R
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
                    InamiTooltip("Back") {
                        IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                title = {
                    Text(
                        when (target) {
                            is EditTarget.Widget -> "Home screen widget"
                            is EditTarget.Preset -> style.displayName()
                        },
                        maxLines = 1,
                    )
                },
                subtitle = {
                    AnimatedContent(
                        targetState = when {
                            editor.draft -> R.string.studio_change_something
                            editor.saving -> R.string.studio_saving
                            else -> R.string.studio_all_changes_saved
                        },
                        transitionSpec = InamiMotion.current.crossfade(),
                        label = "editorSaveState",
                    ) { state -> Text(stringResource(state), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                },
                titleHorizontalAlignment = Alignment.Start,
                actions = {
                    InamiTooltip("Undo") {
                        IconButton(onClick = { haptic.quickClick(); viewModel.undo() }, enabled = editor.canUndo, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                        }
                    }
                    InamiTooltip("Redo") {
                        IconButton(onClick = { haptic.quickClick(); viewModel.redo() }, enabled = editor.canRedo, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
                        }
                    }
                    Box {
                        InamiTooltip("More") {
                            IconButton(onClick = { menuOpen = true }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "More")
                            }
                        }
                        InamiDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (target is EditTarget.Preset) {
                                InamiDropdownMenuItem(text = "Rename", onClick = { menuOpen = false; renameOpen = true })
                                InamiDropdownMenuItem(text = "Add to home screen", onClick = { menuOpen = false; viewModel.pin(style.layout.family, style) })
                            } else {
                                InamiDropdownMenuItem(text = stringResource(R.string.studio_pick_a_look), onClick = { menuOpen = false; applyOpen = true })
                            }
                            InamiDropdownMenuItem(text = stringResource(R.string.studio_save_as_a_new_look), onClick = { menuOpen = false; saveAsOpen = true })
                            InamiDropdownMenuItem(text = stringResource(R.string.studio_start_over), onClick = { menuOpen = false; viewModel.resetToLayoutDefault() })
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
                    .clip(StageShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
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
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        text = { Text(entry.label) },
                    )
                }
            }
            AnimatedContent(
                targetState = tab,
                transitionSpec = InamiMotion.current.crossfade(),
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
        NameDialog(stringResource(R.string.studio_rename_look), style.displayName(), "Rename", onDismiss = { renameOpen = false }) { name ->
            renameOpen = false
            viewModel.edit { it.copy(name = name) }
        }
    }
    if (saveAsOpen) {
        NameDialog(stringResource(R.string.studio_save_as_a_new_look), "${style.displayName()} copy", "Save", onDismiss = { saveAsOpen = false }) { name ->
            saveAsOpen = false
            viewModel.saveAsPreset(name)
        }
    }
    if (applyOpen && target is EditTarget.Widget) {
        LookPickerSheet(
            looks = studio.presets + WidgetPresets.all,
            current = style,
            snapshot = snapshot,
            viewModel = viewModel,
            onDismiss = { applyOpen = false },
            onPick = { preset ->
                applyOpen = false
                viewModel.applyToWidget(target.appWidgetId, preset)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LookPickerSheet(
    looks: List<WidgetStyle>,
    current: WidgetStyle,
    snapshot: NowPlayingSnapshot,
    viewModel: WidgetStudioViewModel,
    onDismiss: () -> Unit,
    onPick: (WidgetStyle) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            stringResource(R.string.studio_pick_a_look),
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        LookGrid(
            looks = looks,
            own = current.layout.family,
            selectedId = looks.firstOrNull { it.sameLook(current) }?.id,
            snapshot = snapshot,
            viewModel = viewModel,
            contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 8.dp, bottom = 24.dp),
            onPick = onPick,
        )
    }
}

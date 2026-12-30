package com.tanos.inami.feature.shell.settings.equalizer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.HeroButton
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiRowIcon
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.predictiveBack
import com.tanos.inami.designsystem.component.rememberPredictiveBack
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.health.FeatureLine
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.toggleButtonShapesFor
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.EqualizerAssignmentTargetType
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.EqualizerUiMode
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.formatGain
import kotlin.math.log10

@Composable
fun EqualizerRoute(
    onNavigateUp: () -> Unit,
    viewModel: EqualizerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val requestNavigateUp = {
        if (viewModel.requestNavigateUp()) onNavigateUp()
    }
    val backPreview = rememberPredictiveBack(onBack = requestNavigateUp)
    var showAutoEq by rememberSaveable { mutableStateOf(false) }
    DisposableEffect(viewModel) {
        viewModel.setScreenVisible(true)
        viewModel.startListeningLab()
        onDispose {
            viewModel.setScreenVisible(false)
            viewModel.finishListeningLab(returnPreviousSong = true)
        }
    }
    LaunchedEffect(state.leaveReady) {
        if (state.leaveReady) {
            viewModel.consumeLeaveReady()
            onNavigateUp()
        }
    }
    Box(Modifier.predictiveBack(backPreview)) {
        EqualizerScreen(
            state = state,
            onNavigateUp = requestNavigateUp,
            onEnabledChange = viewModel::setEnabled,
            onPresetSelected = viewModel::requestPresetSelection,
            onUiModeChange = viewModel::setUiMode,
            onSave = { viewModel.requestSave() },
            onRevert = viewModel::revertChanges,
            onOpenAutoEq = { showAutoEq = true },
            graphEditor = {
                val spectrum by viewModel.spectrum.collectAsStateWithLifecycle()
                EqualizerInteractiveGraph(state.copy(spectrum = spectrum), viewModel, Modifier.fillMaxWidth())
            },
            listeningLab = {
                val meters by viewModel.meters.collectAsStateWithLifecycle()
                ListeningLabSection(state.copy(meters = meters), viewModel)
            },
            frequencyEditor = {
                val spectrum by viewModel.spectrum.collectAsStateWithLifecycle()
                EqualizerFrequencyEditor(state.copy(spectrum = spectrum), viewModel, Modifier.fillMaxWidth())
            },
            assignments = { AssignmentSection(state, viewModel) },
            importExport = { ImportExportSection(state, viewModel) },
        )
    }
    if (showAutoEq) {
        AutoEqSheet(
            // Only headphones, USB DACs and Bluetooth outputs can name a model worth searching for.
            detectedName = state.outputRoute.takeIf { route ->
                route.assignmentKeys.any { (type, _) -> type != EqualizerAssignmentTargetType.OUTPUT_DEVICE }
            }?.label,
            onApply = { label, profileText ->
                viewModel.applyAutoEqProfile(label, profileText)
                showAutoEq = false
            },
            onDismiss = { showAutoEq = false },
        )
    }
    if (state.saveDialogVisible) {
        SavePresetDialog(state, viewModel)
    } else {
        state.pendingNavigation?.let {
            UnsavedChangesDialog(state, viewModel)
        }
    }
}

@Composable
fun EqualizerScreen(
    state: EqualizerUiState,
    onNavigateUp: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onPresetSelected: (String) -> Unit,
    onUiModeChange: (EqualizerUiMode) -> Unit,
    onSave: () -> Unit,
    onRevert: () -> Unit,
    onOpenAutoEq: () -> Unit,
    graphEditor: @Composable () -> Unit,
    listeningLab: @Composable () -> Unit,
    frequencyEditor: @Composable () -> Unit,
    assignments: @Composable () -> Unit,
    importExport: @Composable () -> Unit,
) {
    val enabled = state.settings.enabled
    val editorAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.55f,
        animationSpec = InamiMotion.current.effects(),
        label = "equalizerEditorAlpha",
    )
    Scaffold(
        topBar = {
            InamiTopBar(
                title = stringResource(R.string.settings_equalizer),
                onNavigateUp = onNavigateUp,
                navigationLabel = stringResource(R.string.settings_navigate_up),
                actions = {
                    AutoEqButton(onOpenAutoEq)
                    PowerToggle(enabled, onEnabledChange)
                },
            )
        },
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val horizontalPadding = if (maxWidth >= 840.dp) 48.dp else 16.dp
            val listState = rememberLazyListState()
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 1_100.dp).scrollTopFade(listState),
                state = listState,
                contentPadding = PaddingValues(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = 8.dp,
                    bottom = 32.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(key = "hero") {
                    EqualizerHero(
                        state = state,
                        onEnable = { onEnabledChange(true) },
                        onSave = onSave,
                        onRevert = onRevert,
                    )
                }
                if (enabled) item(key = "paused") {
                    FeatureLine(
                        FeatureId.EQUALIZER,
                        Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, cardShapes.large),
                    )
                }
                item(key = "presets") {
                    PresetToggleRow(
                        state = state,
                        onPresetSelected = onPresetSelected,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item(key = "graph") { Box(Modifier.alpha(editorAlpha)) { graphEditor() } }
                item(key = "lab") { listeningLab() }
                item(key = "mode") {
                    InamiConnectedChoiceGroup(
                        options = EqualizerUiMode.entries,
                        selected = state.settings.uiMode,
                        onSelect = onUiModeChange,
                        label = { it.label() },
                        icon = { it.icon() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item(key = "editor") { Box(Modifier.alpha(editorAlpha)) { frequencyEditor() } }
                item(key = "assignments") { assignments() }
                item(key = "io") { importExport() }
            }
        }
    }
}

/** AutoEq entry point beside the power toggle: the brand lockup on a tonal surface. */
@Composable
private fun AutoEqButton(onClick: () -> Unit) {
    val haptic = LocalHapticController.current
    InamiTooltip(stringResource(R.string.settings_browse_autoeq_profiles)) {
        Surface(
            onClick = { haptic.quickClick(); onClick() },
            shape = cardShapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.padding(end = 8.dp),
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_autoeq_logo),
                    contentDescription = stringResource(R.string.settings_browse_autoeq_profiles),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.height(18.dp),
                )
            }
        }
    }
}

/** Power morphs from a rounded square (off) to a full circle (on), the M3 Expressive toggle shape. */
@Composable
private fun PowerToggle(enabled: Boolean, onEnabledChange: (Boolean) -> Unit) {
    val haptic = LocalHapticController.current
    val label = if (enabled) stringResource(R.string.settings_turn_equalizer_off) else stringResource(R.string.settings_turn_equalizer_on)
    InamiTooltip(label) {
        FilledIconToggleButton(
            checked = enabled,
            onCheckedChange = {
                if (it) haptic.successPulse() else haptic.toggleSwitch()
                onEnabledChange(it)
            },
            shapes = IconButtonDefaults.toggleableShapes(),
            modifier = Modifier.padding(end = 8.dp),
        ) {
            Icon(Icons.Filled.PowerSettingsNew, contentDescription = label)
        }
    }
}

@Composable
private fun EqualizerHero(
    state: EqualizerUiState,
    onEnable: () -> Unit,
    onSave: () -> Unit,
    onRevert: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val enabled = state.settings.enabled
    val container by animateColorAsState(
        if (enabled) colors.primaryContainer else colors.surfaceContainerHigh,
        motion.effects(),
        label = "equalizerHeroContainer",
    )
    val content by animateColorAsState(
        if (enabled) colors.onPrimaryContainer else colors.onSurfaceVariant,
        motion.effects(),
        label = "equalizerHeroContent",
    )
    val accent = if (enabled) colors.primary else colors.outline
    val preset = state.activePreset
    Surface(
        shape = cardShape(32.dp),
        color = container,
        contentColor = content,
        modifier = Modifier.fillMaxWidth().animateContentSize(motion.spatial()),
    ) {
        RevealColumn(Modifier.padding(20.dp), spacing = 14.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                MorphingShapeBadge(
                    from = MaterialShapes.Cookie9Sided,
                    to = MaterialShapes.Sunny,
                    morphed = enabled,
                    color = accent,
                    rotation = if (state.isDirty) 30f else 0f,
                    modifier = Modifier.size(64.dp),
                ) {
                    Icon(
                        Icons.Filled.GraphicEq,
                        contentDescription = null,
                        tint = if (enabled) colors.onPrimary else colors.surface,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        if (enabled) stringResource(R.string.settings_now_shaping_your_sound) else stringResource(R.string.settings_equalizer_is_off),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    AnimatedContent(
                        targetState = preset.name,
                        transitionSpec = {
                            (fadeIn(motion.effects()) + slideInVertically(motion.spatial()) { it / 3 }) togetherWith
                                (fadeOut(motion.fastEffects()) + slideOutVertically(motion.fastSpatial()) { -it / 3 })
                        },
                        label = "Preset name",
                    ) { name ->
                        Text(
                            name,
                            style = MaterialTheme.typography.headlineMediumEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    preset.description?.takeIf(String::isNotBlank)?.let { description ->
                        Text(
                            description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = content.copy(alpha = 0.8f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            ResponsePreview(
                preset = preset,
                line = accent,
                modifier = Modifier.fillMaxWidth().height(72.dp),
            )

            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HeroChip(Icons.Filled.Tune, "${preset.bands.size} bands", content)
                HeroChip(Icons.Filled.Headphones, state.outputRoute.label, content)
                HeroChip(Icons.AutoMirrored.Filled.VolumeDown, stringResource(R.string.settings_preamp, formatGain(preset.preamp.userPreampDb)), content)
                if (state.settings.assignmentAutomationEnabled) HeroChip(Icons.Filled.AutoMode, stringResource(R.string.settings_follows_output), content)
            }

            AnimatedVisibility(
                visible = !enabled,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
            ) {
                Button(
                    onClick = { haptic.successPulse(); onEnable() },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Icon(Icons.Filled.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.settings_turn_on_to_hear_your_edits))
                }
            }

            AnimatedVisibility(
                visible = state.isDirty,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
            ) {
                Surface(shape = cardShape(20.dp), color = colors.surfaceContainerLowest) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(Modifier.size(8.dp).background(colors.tertiary, CircleShape))
                        Text(
                            stringResource(R.string.settings_unsaved_changes),
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { haptic.quickClick(); onRevert() }, shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(R.string.settings_revert))
                        }
                        Button(onClick = { haptic.successPulse(); onSave() }, shapes = ButtonDefaults.shapes()) {
                            Text(if (state.sourcePresetKind == PresetKind.BUILT_IN) stringResource(R.string.settings_save_as_new) else stringResource(R.string.settings_save))
                        }
                    }
                }
            }

            state.errorMessage?.let { message ->
                Text(message, color = colors.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun HeroChip(icon: ImageVector, label: String, content: Color) {
    Surface(shape = badgeShape, color = content.copy(alpha = 0.1f), contentColor = content) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelLarge.tabularFigures(), maxLines = 1)
        }
    }
}

/** The preset's summed response as a soft filled curve; the full editor stays below. */
@Composable
private fun ResponsePreview(preset: EqualizerPreset, line: Color, modifier: Modifier = Modifier) {
    val response = remember(preset) { calculateResponse(preset) }
    val midline = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val path = remember { Path() }
    val fill = remember { Path() }
    val description = remember(response) {
        val peak = response.maxByOrNull { kotlin.math.abs(it.gainDb) }
        if (peak == null || kotlin.math.abs(peak.gainDb) < 0.1) "Flat response" else "Largest change ${formatGain(peak.gainDb)}"
    }
    Canvas(modifier.semantics { contentDescription = description }) {
        val range = maxOf(6.0, response.maxOfOrNull { kotlin.math.abs(it.gainDb) } ?: 0.0) * 1.15
        fun x(frequency: Double) = (log10(frequency / 20.0) / 3.0).toFloat() * size.width
        fun y(gain: Double) = ((range - gain.coerceIn(-range, range)) / (2 * range)).toFloat() * size.height
        val zero = size.height / 2f
        drawLine(midline, Offset(0f, zero), Offset(size.width, zero), strokeWidth = 1.dp.toPx())
        path.reset()
        fill.reset()
        fill.moveTo(0f, zero)
        response.forEachIndexed { index, point ->
            val px = x(point.frequencyHz)
            val py = y(point.gainDb)
            if (index == 0) path.moveTo(px, py) else path.lineTo(px, py)
            fill.lineTo(px, py)
        }
        fill.lineTo(size.width, zero)
        fill.close()
        drawPath(fill, Brush.verticalGradient(listOf(line.copy(alpha = 0.32f), line.copy(alpha = 0.04f))))
        drawPath(path, line, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** Presets as M3 Expressive toggle buttons: the chosen one fills and squares off its corners. */
@Composable
private fun PresetToggleRow(
    state: EqualizerUiState,
    onPresetSelected: (String) -> Unit,
    modifier: Modifier,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val listState = rememberLazyListState()
    val selectedIndex = state.presets.indexOfFirst { it.id == state.sourcePresetId }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0) listState.animateScrollToItem(selectedIndex)
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.settings_presets), style = MaterialTheme.typography.titleMediumEmphasized)
        LazyRow(state = listState, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.presets, key = EqualizerPreset::id) { preset ->
                val selected = preset.id == state.sourcePresetId
                val edited = state.isDirty && selected
                ToggleButton(
                    checked = selected,
                    onCheckedChange = {
                        if (!selected) {
                            haptic.pillTabSwitch()
                            onPresetSelected(preset.id)
                        }
                    },
                    shapes = toggleButtonShapesFor(ToggleButtonDefaults.MinHeight),
                ) {
                    AnimatedContent(
                        targetState = edited,
                        transitionSpec = {
                            (fadeIn(motion.fastEffects()) + slideInVertically(motion.fastSpatial()) { it / 2 }) togetherWith
                                (fadeOut(motion.fastEffects()) + slideOutVertically(motion.fastSpatial()) { -it / 2 })
                        },
                        label = "Preset edited state",
                    ) { isEdited ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (isEdited) Box(Modifier.size(6.dp).background(MaterialTheme.colorScheme.tertiary, CircleShape))
                            Text(preset.name, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SavePresetDialog(state: EqualizerUiState, viewModel: EqualizerViewModel) {
    val haptic = LocalHapticController.current
    var name by rememberSaveable(state.sourcePresetId, state.saveDialogVisible) {
        mutableStateOf(state.activePreset.name)
    }
    var description by rememberSaveable(state.sourcePresetId, state.saveDialogVisible) {
        mutableStateOf(state.activePreset.description.orEmpty())
    }
    AlertDialog(
        onDismissRequest = viewModel::dismissSaveDialog,
        title = { Text(if (state.sourcePresetKind == PresetKind.BUILT_IN) stringResource(R.string.settings_save_preset) else stringResource(R.string.settings_save_changes), style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.settings_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.settings_description)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.sourcePresetKind == PresetKind.USER) {
                    TextButton(
                        enabled = name.isNotBlank(),
                        onClick = {
                            haptic.quickClick()
                            viewModel.saveWorkingPreset(name, description, PresetSaveMode.SAVE_AS_NEW)
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(stringResource(R.string.settings_save_as_new)) }
                }
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        haptic.successPulse()
                        viewModel.saveWorkingPreset(
                            name,
                            description,
                            if (state.sourcePresetKind == PresetKind.BUILT_IN) {
                                PresetSaveMode.SAVE_AS_NEW
                            } else {
                                PresetSaveMode.UPDATE_EXISTING
                            },
                        )
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(if (state.sourcePresetKind == PresetKind.BUILT_IN) stringResource(R.string.settings_save) else stringResource(R.string.settings_save_changes))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { haptic.quickClick(); viewModel.dismissSaveDialog() }, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.shell_cancel))
            }
        },
    )
}

@Composable
private fun UnsavedChangesDialog(state: EqualizerUiState, viewModel: EqualizerViewModel) {
    val haptic = LocalHapticController.current
    val builtIn = state.sourcePresetKind == PresetKind.BUILT_IN
    AlertDialog(
        onDismissRequest = viewModel::cancelPendingNavigation,
        icon = { InamiRowIcon(Icons.Filled.GraphicEq) },
        title = {
            Text(
                stringResource(R.string.equalizer_keep_your_changes),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Text(
                stringResource(
                    if (builtIn) R.string.equalizer_you_edited_built_in else R.string.equalizer_you_edited,
                    state.savedBaseline.name,
                ),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                HeroButton(
                    label = stringResource(if (builtIn) R.string.settings_save_as_new_preset else R.string.settings_save),
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { viewModel.requestSave() },
                )
                TextButton(
                    onClick = { haptic.quickClick(); viewModel.discardPendingNavigation() },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.equalizer_leave_without_saving)) }
                TextButton(
                    onClick = { haptic.quickClick(); viewModel.cancelPendingNavigation() },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.equalizer_keep_editing)) }
            }
        },
    )
}

private fun EqualizerUiMode.label(): String = when (this) {
    EqualizerUiMode.SIMPLE -> "Simple"
    EqualizerUiMode.ADVANCED -> "Advanced"
}

private fun EqualizerUiMode.icon(): ImageVector = when (this) {
    EqualizerUiMode.SIMPLE -> Icons.Filled.GraphicEq
    EqualizerUiMode.ADVANCED -> Icons.Filled.Tune
}

package com.tanos.inami.feature.shell.settings.equalizer

import androidx.compose.foundation.lazy.rememberLazyListState
import com.tanos.inami.designsystem.InamiMotion
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.model.EqualizerBand
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.EqualizerUiMode
import com.tanos.inami.playback.audio.equalizer.FilterCoefficientFactory
import kotlin.math.log10
import kotlin.math.pow
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.rememberSliderDetentHaptics

@Composable
fun EqualizerRoute(
    onNavigateUp: () -> Unit,
    viewModel: EqualizerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val requestNavigateUp = {
        if (viewModel.requestNavigateUp()) onNavigateUp()
    }
    BackHandler(onBack = requestNavigateUp)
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
    EqualizerScreen(
        state = state,
        onNavigateUp = requestNavigateUp,
        onEnabledChange = viewModel::setEnabled,
        onPresetSelected = viewModel::requestPresetSelection,
        onUiModeChange = viewModel::setUiMode,
        onSave = { viewModel.requestSave() },
        onRevert = viewModel::revertChanges,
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
    if (state.saveDialogVisible) {
        SavePresetDialog(state, viewModel)
    } else {
        state.pendingNavigation?.let {
            UnsavedChangesDialog(state, viewModel)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerScreen(
    state: EqualizerUiState,
    onNavigateUp: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onPresetSelected: (String) -> Unit,
    onUiModeChange: (EqualizerUiMode) -> Unit,
    onSave: () -> Unit,
    onRevert: () -> Unit,
    graphEditor: @Composable () -> Unit,
    listeningLab: @Composable () -> Unit,
    frequencyEditor: @Composable () -> Unit,
    assignments: @Composable () -> Unit,
    importExport: @Composable () -> Unit,
) {
    val haptic = LocalHapticController.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Equalizer") },
                navigationIcon = {
                    IconButton(onClick = { haptic.sectionClose(); onNavigateUp() }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Navigate up")
                    }
                },
                actions = {
                    Switch(
                        checked = state.settings.enabled,
                        onCheckedChange = { haptic.toggleSwitch(); onEnabledChange(it) },
                    )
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
                    bottom = 32.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    EqualizerOverview(
                        state = state,
                        onSave = onSave,
                        onRevert = onRevert,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    PresetCarousel(
                        state = state,
                        onPresetSelected = onPresetSelected,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item { graphEditor() }
                item { listeningLab() }
                item {
                    EqualizerModeSelector(
                        state = state,
                        onUiModeChange = onUiModeChange,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item { frequencyEditor() }
                item { assignments() }
                item { importExport() }
            }
        }
    }
}

@Composable
private fun EqualizerOverview(
    state: EqualizerUiState,
    onSave: () -> Unit,
    onRevert: () -> Unit,
    modifier: Modifier,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val statusColor by animateColorAsState(
        targetValue = if (state.isDirty) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = InamiMotion.current.fastEffects(),
        label = "Equalizer save status color",
    )
    val revertContentColor by animateColorAsState(
        targetValue = if (state.isDirty) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        },
        animationSpec = InamiMotion.current.fastEffects(),
        label = "Equalizer revert color",
    )
    val saveContainerColor by animateColorAsState(
        targetValue = if (state.isDirty) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
        },
        animationSpec = InamiMotion.current.fastEffects(),
        label = "Equalizer save container color",
    )
    val saveContentColor by animateColorAsState(
        targetValue = if (state.isDirty) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        },
        animationSpec = InamiMotion.current.fastEffects(),
        label = "Equalizer save content color",
    )

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AnimatedContent(
            targetState = state.activePreset.name,
            transitionSpec = {
                (fadeIn(motion.effects()) + slideInVertically(motion.spatial()) { it / 3 }) togetherWith
                    (fadeOut(motion.fastEffects()) + slideOutVertically(motion.fastSpatial()) { -it / 3 })
            },
            label = "Preset name",
        ) { name ->
            Text(name, style = MaterialTheme.typography.headlineSmall)
        }
        AnimatedContent(
            targetState = state.activePreset.description ?: "Custom equalizer preset",
            transitionSpec = {
                (fadeIn(motion.effects()) + slideInVertically(motion.spatial()) { it / 4 }) togetherWith
                    (fadeOut(motion.effects()) + slideOutVertically(motion.spatial()) { -it / 4 })
            },
            modifier = Modifier.animateContentSize(InamiMotion.current.spatial()),
            label = "Preset description",
        ) { description ->
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedContent(
                targetState = state.isDirty,
                transitionSpec = {
                    (fadeIn(motion.fastEffects()) + slideInVertically(motion.fastSpatial()) { it / 2 }) togetherWith
                        (fadeOut(motion.fastEffects()) + slideOutVertically(motion.fastSpatial()) { -it / 2 })
                },
                modifier = Modifier.weight(1f),
                label = "Equalizer save status",
            ) { isDirty ->
                Text(
                    if (isDirty) "Unsaved changes" else "Saved",
                    color = statusColor,
                )
            }
            TextButton(
                onClick = { haptic.quickClick(); onRevert() },
                enabled = state.isDirty,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = revertContentColor,
                    disabledContentColor = revertContentColor,
                ),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("Revert")
            }
            Button(
                onClick = { haptic.successPulse(); onSave() },
                enabled = state.isDirty,
                colors = ButtonDefaults.buttonColors(
                    containerColor = saveContainerColor,
                    contentColor = saveContentColor,
                    disabledContainerColor = saveContainerColor,
                    disabledContentColor = saveContentColor,
                ),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("Save")
            }
        }
        state.errorMessage?.let { message ->
            Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PresetCarousel(
    state: EqualizerUiState,
    onPresetSelected: (String) -> Unit,
    modifier: Modifier,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Presets", style = MaterialTheme.typography.titleMedium)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.presets, key = EqualizerPreset::id) { preset ->
                val edited = state.isDirty && preset.id == state.sourcePresetId
                FilterChip(
                    shape = RoundedCornerShape(32.dp),
                    selected = preset.id == state.sourcePresetId,
                    onClick = { haptic.quickClick(); onPresetSelected(preset.id) },
                    label = {
                        AnimatedContent(
                            targetState = if (edited) "${preset.name} · Edited" else preset.name,
                            transitionSpec = {
                                (fadeIn(motion.fastEffects()) + slideInVertically(motion.fastSpatial()) { it / 2 }) togetherWith
                                    (fadeOut(motion.fastEffects()) + slideOutVertically(motion.fastSpatial()) { -it / 2 })
                            },
                            label = "Preset edited state",
                        ) { label ->
                            Text(label)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun EqualizerModeSelector(
    state: EqualizerUiState,
    onUiModeChange: (EqualizerUiMode) -> Unit,
    modifier: Modifier,
) {
    val haptic = LocalHapticController.current
    Row(
        modifier.animateContentSize(InamiMotion.current.spatial()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        EqualizerUiMode.entries.forEach { mode ->
            FilterChip(
                shape = RoundedCornerShape(32.dp),
                selected = state.settings.uiMode == mode,
                onClick = { haptic.quickClick(); onUiModeChange(mode) },
                label = { Text(mode.name.lowercase().replaceFirstChar(Char::uppercase)) },
            )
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
        title = { Text(if (state.sourcePresetKind == PresetKind.BUILT_IN) "Save preset" else "Save changes") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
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
                    ) { Text("Save as new") }
                }
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        haptic.quickClick()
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
                    Text(if (state.sourcePresetKind == PresetKind.BUILT_IN) "Save" else "Save changes")
                }
            }
        },
        dismissButton = { TextButton(onClick = { haptic.quickClick(); viewModel.dismissSaveDialog() }, shapes = ButtonDefaults.shapes()) { Text("Cancel") } },
    )
}

@Composable
private fun UnsavedChangesDialog(state: EqualizerUiState, viewModel: EqualizerViewModel) {
    val haptic = LocalHapticController.current
    AlertDialog(
        onDismissRequest = viewModel::cancelPendingNavigation,
        title = { Text("Unsaved changes") },
        text = {
            Text(
                if (state.sourcePresetKind == PresetKind.BUILT_IN) {
                    "Save this edited built-in as a new preset, discard the draft, or stay here."
                } else {
                    "Save changes to this preset, discard the draft, or stay here."
                },
            )
        },
        confirmButton = {
            Button(onClick = { haptic.quickClick(); viewModel.requestSave() }, shapes = ButtonDefaults.shapes()) {
                Text(if (state.sourcePresetKind == PresetKind.BUILT_IN) "Save as new preset" else "Save changes")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { haptic.quickClick(); viewModel.discardPendingNavigation() }, shapes = ButtonDefaults.shapes()) { Text("Discard changes") }
                TextButton(onClick = { haptic.quickClick(); viewModel.cancelPendingNavigation() }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            }
        },
    )
}
@Composable
private fun BandCard(
    band: EqualizerBand,
    advanced: Boolean,
    onBandChange: (String, (EqualizerBand) -> EqualizerBand) -> Unit,
) {
    val frequencyTicks = rememberSliderDetentHaptics(0f..1f)
    val gainTicks = rememberSliderDetentHaptics(-24f..24f, detents = 48)
    val qTicks = rememberSliderDetentHaptics(0.05f..10f)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(band.label ?: band.type.name.replace('_', ' '), style = MaterialTheme.typography.titleSmall)
            if (advanced) {
                Text("${band.frequencyHz.toInt()} Hz", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = frequencyToSlider(band.frequencyHz),
                    onValueChange = { value ->
                        frequencyTicks(value)
                        onBandChange(band.id) { it.copy(frequencyHz = sliderToFrequency(value)) }
                    },
                    valueRange = 0f..1f,
                )
            }
            Text("Gain ${"%.1f".format(band.gainDb)} dB", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = band.gainDb.toFloat(),
                onValueChange = { value -> gainTicks(value); onBandChange(band.id) { it.copy(gainDb = value.toDouble()) } },
                valueRange = -24f..24f,
            )
            if (advanced) {
                Text("Q ${"%.2f".format(band.q)}", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = band.q.toFloat(),
                    onValueChange = { value -> qTicks(value); onBandChange(band.id) { it.copy(q = value.toDouble()) } },
                    valueRange = 0.05f..10f,
                )
            }
        }
    }
}

@Composable
private fun EqualizerResponseGraph(
    preset: EqualizerPreset,
    spectrumLevelsDb: FloatArray,
    modifier: Modifier = Modifier,
) {
    val response = remember(preset) {
        val sampleRate = 48_000
        val sections = preset.bands.filter(EqualizerBand::enabled)
            .flatMap { FilterCoefficientFactory.create(it, sampleRate) }
        List(128) { index ->
            val frequency = 20.0 * (20_000.0 / 20.0).pow(index.toDouble() / 127.0)
            val db = preset.preamp.userPreampDb + sections.sumOf { it.magnitudeDb(frequency, sampleRate) }
            frequency to db.coerceIn(-36.0, 36.0)
        }
    }
    val grid = MaterialTheme.colorScheme.outlineVariant
    val line = MaterialTheme.colorScheme.primary
    val spectrumColor = MaterialTheme.colorScheme.tertiary
    Canvas(modifier.background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(24.dp))) {
        repeat(7) { index ->
            val y = size.height * index / 6f
            drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        }
        if (spectrumLevelsDb.size > 1) {
            val spectrumPath = Path().apply { moveTo(0f, size.height) }
            spectrumLevelsDb.forEachIndexed { index, db ->
                val x = size.width * index / (spectrumLevelsDb.size - 1)
                val y = ((0f - db.coerceIn(-90f, 0f)) / 90f * size.height).coerceIn(0f, size.height)
                spectrumPath.lineTo(x, y)
            }
            spectrumPath.lineTo(size.width, size.height)
            spectrumPath.close()
            drawPath(spectrumPath, spectrumColor.copy(alpha = 0.22f))
        }
        val path = Path()
        response.forEachIndexed { index, (_, db) ->
            val x = size.width * index / (response.size - 1)
            val y = ((36.0 - db) / 72.0 * size.height).toFloat()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, line, style = Stroke(width = 3.dp.toPx()))
    }
}

private fun frequencyToSlider(frequency: Double): Float =
    (log10(frequency.coerceIn(20.0, 20_000.0) / 20.0) / log10(1_000.0)).toFloat()

private fun sliderToFrequency(value: Float): Double =
    20.0 * 1_000.0.pow(value.coerceIn(0f, 1f).toDouble())

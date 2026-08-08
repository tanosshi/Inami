package com.tanos.inami.feature.shell.settings.equalizer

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.model.EqualizerBand
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.EqualizerUiMode
import com.tanos.inami.playback.audio.equalizer.FilterCoefficientFactory
import kotlin.math.log10
import kotlin.math.pow

@Composable
fun EqualizerRoute(
    onNavigateUp: () -> Unit,
    viewModel: EqualizerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    DisposableEffect(viewModel) {
        viewModel.startListeningLab()
        onDispose { viewModel.finishListeningLab(returnPreviousSong = true) }
    }
    EqualizerScreen(
        state = state,
        onNavigateUp = onNavigateUp,
        onEnabledChange = viewModel::setEnabled,
        onPresetSelected = viewModel::activatePreset,
        onUiModeChange = viewModel::setUiMode,
        onBandChange = viewModel::updateBand,
        tools = { EqualizerTools(state, viewModel) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerScreen(
    state: EqualizerUiState,
    onNavigateUp: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onPresetSelected: (String) -> Unit,
    onUiModeChange: (EqualizerUiMode) -> Unit,
    onBandChange: (String, (EqualizerBand) -> EqualizerBand) -> Unit,
    tools: @Composable () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Equalizer") },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Navigate up")
                    }
                },
                actions = {
                    Switch(
                        checked = state.settings.enabled,
                        onCheckedChange = onEnabledChange,
                    )
                },
            )
        },
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            val wide = maxWidth >= 840.dp
            if (wide) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    LazyColumn(
                        modifier = Modifier.weight(1.15f),
                        contentPadding = PaddingValues(bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        item {
                            EqualizerOverview(
                                state = state,
                                onPresetSelected = onPresetSelected,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        item { tools() }
                    }
                    EqualizerControls(
                        state = state,
                        onUiModeChange = onUiModeChange,
                        onBandChange = onBandChange,
                        modifier = Modifier.weight(0.85f),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        EqualizerOverview(
                            state = state,
                            onPresetSelected = onPresetSelected,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item { tools() }
                    item {
                        EqualizerControls(
                            state = state,
                            onUiModeChange = onUiModeChange,
                            onBandChange = onBandChange,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EqualizerOverview(
    state: EqualizerUiState,
    onPresetSelected: (String) -> Unit,
    modifier: Modifier,
) {
    Column(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = if (state.settings.enabled) state.activePreset.name else "Equalizer off",
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = state.activePreset.description ?: "Custom sound profile",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        EqualizerResponseGraph(
            preset = state.activePreset,
            spectrumLevelsDb = state.spectrum.levelsDb,
            modifier = Modifier.fillMaxWidth().height(240.dp),
        )
        Text("Presets", style = MaterialTheme.typography.titleMedium)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.presets, key = EqualizerPreset::id) { preset ->
                FilterChip(
                    selected = preset.id == state.activePreset.id,
                    onClick = { onPresetSelected(preset.id) },
                    label = { Text(preset.name) },
                )
            }
        }
        state.errorMessage?.let { message ->
            Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun EqualizerControls(
    state: EqualizerUiState,
    onUiModeChange: (EqualizerUiMode) -> Unit,
    onBandChange: (String, (EqualizerBand) -> EqualizerBand) -> Unit,
    modifier: Modifier,
) {
    Column(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EqualizerUiMode.entries.forEach { mode ->
                FilterChip(
                    selected = state.settings.uiMode == mode,
                    onClick = { onUiModeChange(mode) },
                    label = { Text(mode.name.lowercase().replaceFirstChar(Char::uppercase)) },
                )
            }
        }
        Text("Bands", style = MaterialTheme.typography.titleMedium)
        if (state.activePreset.bands.isEmpty()) {
            Text(
                "Flat has no active filters. Choose a preset to start shaping sound.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.activePreset.bands.forEach { band ->
            BandCard(
                band = band,
                advanced = state.settings.uiMode == EqualizerUiMode.ADVANCED,
                onBandChange = onBandChange,
            )
        }
    }
}


@Composable
private fun BandCard(
    band: EqualizerBand,
    advanced: Boolean,
    onBandChange: (String, (EqualizerBand) -> EqualizerBand) -> Unit,
) {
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
                        onBandChange(band.id) { it.copy(frequencyHz = sliderToFrequency(value)) }
                    },
                    valueRange = 0f..1f,
                )
            }
            Text("Gain ${"%.1f".format(band.gainDb)} dB", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = band.gainDb.toFloat(),
                onValueChange = { value -> onBandChange(band.id) { it.copy(gainDb = value.toDouble()) } },
                valueRange = -24f..24f,
            )
            if (advanced) {
                Text("Q ${"%.2f".format(band.q)}", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = band.q.toFloat(),
                    onValueChange = { value -> onBandChange(band.id) { it.copy(q = value.toDouble()) } },
                    valueRange = 0.05f..10f,
                )
            }
        }
    }
}

@Composable
private fun EqualizerResponseGraph(
    preset: EqualizerPreset,
    spectrumLevelsDb: List<Float>,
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

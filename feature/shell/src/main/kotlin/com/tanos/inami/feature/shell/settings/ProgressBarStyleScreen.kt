package com.tanos.inami.feature.shell.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.player.PlaybackProgressBar
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.playback.analysis.WaveformData

@Composable
fun ProgressBarStyleRoute(
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    ProgressBarStyleScreen(
        selected = settings.progressBarStyle,
        fluid = settings.fluidProgressEnabled,
        onSelect = viewModel::setProgressBarStyle,
        onFluidChange = viewModel::setFluidProgressEnabled,
        contentPadding = contentPadding,
    )
}

@Composable
private fun ProgressBarStyleScreen(
    selected: ProgressBarStyle,
    fluid: Boolean,
    onSelect: (ProgressBarStyle) -> Unit,
    onFluidChange: (Boolean) -> Unit,
    contentPadding: PaddingValues,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                text = "Choose how playback progress appears in every player.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            )
        }
        item {
            Surface(
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Fluid progress movement", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Continuously glides between playback updates.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = fluid, onCheckedChange = onFluidChange)
                }
            }
        }
        items(ProgressBarStyle.entries.size) { index ->
            val style = ProgressBarStyle.entries[index]
            Surface(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .clickable { onSelect(style) },
                shape = MaterialTheme.shapes.large,
                color = if (style == selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
            ) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = style.displayName(),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (style == selected) {
                            Icon(Icons.Filled.Check, contentDescription = "Selected")
                        }
                    }
                    PlaybackProgressBar(
                        progress = 0.58f,
                        onProgressChange = {},
                        onProgressChangeFinished = { onSelect(style) },
                        style = style,
                        activeColor = MaterialTheme.colorScheme.primary,
                        inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
                        waveform = if (style == ProgressBarStyle.WAVEFORM) DemoWaveform else null,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

private fun ProgressBarStyle.displayName(): String = when (this) {
    ProgressBarStyle.ROUNDED -> "Rounded"
    ProgressBarStyle.WAVY -> "Wavy"
    ProgressBarStyle.FLAT -> "Flat"
    ProgressBarStyle.SEGMENTED -> "Segmented"
    ProgressBarStyle.DOTS -> "Dots"
    ProgressBarStyle.CAPSULE -> "Thick capsule"
    ProgressBarStyle.SPLIT_MARKER -> "Split marker"
    ProgressBarStyle.WAVEFORM -> "Waveform"
}

/** Static demo envelope so the picker shows a realistic waveform without decoding anything. */
private val DemoWaveform = WaveformData(
    amplitudes = FloatArray(96) { index ->
        val base = 0.35f + 0.45f * kotlin.math.abs(kotlin.math.sin(index * 0.23f))
        val accent = if (index % 16 < 3) 0.2f else 0f
        (base + accent).coerceIn(0.1f, 1f)
    }
)

package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.feature.player.PlaybackProgressBar
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.playback.analysis.WaveformData

@Composable
fun ProgressBarStyleRoute(
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    ProgressBarStyleScreen(
        defaultStyle = settings.progressBarStyle,
        stateStyles = settings.progressBarStateStyles,
        fluid = settings.fluidProgressEnabled,
        onDefaultStyleSelected = viewModel::setProgressBarStyle,
        onStateStylesChange = viewModel::setProgressBarStateStyles,
        onFluidChange = viewModel::setFluidProgressEnabled,
        contentPadding = contentPadding,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProgressBarStyleScreen(
    defaultStyle: ProgressBarStyle,
    stateStyles: ProgressBarStateStyles,
    fluid: Boolean,
    onDefaultStyleSelected: (ProgressBarStyle) -> Unit,
    onStateStylesChange: (ProgressBarStateStyles) -> Unit,
    onFluidChange: (Boolean) -> Unit,
    contentPadding: PaddingValues,
) {
    var target by rememberSaveable { mutableStateOf(ProgressBarStyleTarget.DEFAULT) }
    val selectedStyle = when (target) {
        ProgressBarStyleTarget.DEFAULT -> defaultStyle
        ProgressBarStyleTarget.DRAGGING -> stateStyles.draggingStyle
        ProgressBarStyleTarget.PAUSED -> stateStyles.pausedStyle
    }
    val customEnabled = when (target) {
        ProgressBarStyleTarget.DEFAULT -> true
        ProgressBarStyleTarget.DRAGGING -> stateStyles.draggingEnabled
        ProgressBarStyleTarget.PAUSED -> stateStyles.pausedEnabled
    }
    val onStyleSelected: (ProgressBarStyle) -> Unit = { style ->
        when (target) {
            ProgressBarStyleTarget.DEFAULT -> onDefaultStyleSelected(style)
            ProgressBarStyleTarget.DRAGGING ->
                onStateStylesChange(stateStyles.copy(draggingStyle = style))
            ProgressBarStyleTarget.PAUSED ->
                onStateStylesChange(stateStyles.copy(pausedStyle = style))
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                text = "Choose how playback progress appears normally, while dragging, and while paused.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            )
        }
        item {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth(),
            ) {
                ProgressBarStyleTarget.entries.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = target == option,
                        onClick = { target = option },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = ProgressBarStyleTarget.entries.size,
                        ),
                        modifier = Modifier.weight(1f),
                        label = { Text(option.label) },
                    )
                }
            }
        }
        item {
            AnimatedVisibility(
                visible = target != ProgressBarStyleTarget.DEFAULT,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                FilledTonalButton(
                    onClick = {
                        when (target) {
                            ProgressBarStyleTarget.DEFAULT -> Unit
                            ProgressBarStyleTarget.DRAGGING -> onStateStylesChange(
                                stateStyles.copy(draggingEnabled = !stateStyles.draggingEnabled),
                            )
                            ProgressBarStyleTarget.PAUSED -> onStateStylesChange(
                                stateStyles.copy(pausedEnabled = !stateStyles.pausedEnabled),
                            )
                        }
                    },
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .fillMaxWidth(),
                ) {
                    Text(
                        if (customEnabled) {
                            "Disable custom ${target.label.lowercase()} style"
                        } else {
                            "Enable custom ${target.label.lowercase()} style"
                        },
                    )
                }
            }
        }
        item {
            Surface(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth(),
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
        item {
            AnimatedVisibility(
                visible = customEnabled,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProgressBarStyle.entries.forEach { style ->
                        Surface(
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .fillMaxWidth()
                                .clickable { onStyleSelected(style) },
                            shape = MaterialTheme.shapes.large,
                            color = if (style == selectedStyle) {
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
                                    if (style == selectedStyle) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = "Selected ${style.displayName()}",
                                        )
                                    }
                                }
                                PlaybackProgressBar(
                                    progress = 0.58f,
                                    onProgressChange = {},
                                    onProgressChangeFinished = { onStyleSelected(style) },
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
        }
    }
}

private enum class ProgressBarStyleTarget(val label: String) {
    DEFAULT("Default"),
    DRAGGING("Dragging"),
    PAUSED("Paused"),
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

private val DemoWaveform = WaveformData(
    amplitudes = FloatArray(96) { index ->
        val base = 0.35f + 0.45f * kotlin.math.abs(kotlin.math.sin(index * 0.23f))
        val accent = if (index % 16 < 3) 0.2f else 0f
        (base + accent).coerceIn(0.1f, 1f)
    },
    loadedFraction = 1f,
)

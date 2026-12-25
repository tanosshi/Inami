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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.player.PlaybackProgressBar
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.playback.analysis.WaveformData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressBarStyleScreen(
    defaultStyle: ProgressBarStyle,
    stateStyles: ProgressBarStateStyles,
    fluid: Boolean,
    onDefaultStyleSelected: (ProgressBarStyle) -> Unit,
    onStateStylesChange: (ProgressBarStateStyles) -> Unit,
    onFluidChange: (Boolean) -> Unit,
    contentPadding: PaddingValues,
) {
    val haptic = LocalHapticController.current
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

    val listState = rememberLazyListState()
    LazyColumn(
        modifier = Modifier.fillMaxSize().scrollTopFade(listState, contentPadding.calculateTopPadding()),
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            InamiConnectedChoiceGroup(
                options = ProgressBarStyleTarget.entries,
                selected = target,
                onSelect = { target = it },
                label = { it.label },
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth(),
            )
        }
        item {
            AnimatedVisibility(
                visible = target != ProgressBarStyleTarget.DEFAULT,
                enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
                exit = fadeOut(InamiMotion.current.effects()) + shrinkVertically(InamiMotion.current.spatial()),
            ) {
                FilledTonalButton(
                    onClick = {
                        haptic.quickClick()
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
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(
                        if (customEnabled) {
                            stringResource(R.string.settings_disable_custom_style, target.label.lowercase())
                        } else {
                            stringResource(R.string.settings_enable_custom_style, target.label.lowercase())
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
                shape = cardShapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_fluid_progress_movement), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.settings_continuously_glides_between_playback),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    InamiSwitch(checked = fluid, onCheckedChange = { haptic.toggleSwitch(); onFluidChange(it) })
                }
            }
        }
        item {
            AnimatedVisibility(
                visible = customEnabled,
                enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
                exit = fadeOut(InamiMotion.current.effects()) + shrinkVertically(InamiMotion.current.spatial()),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProgressBarStyle.entries.forEach { style ->
                        Surface(
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .fillMaxWidth()
                                .clickable { haptic.quickClick(); onStyleSelected(style) },
                            shape = cardShapes.large,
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
                                            contentDescription = stringResource(R.string.settings_selected_2, style.displayName()),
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

internal fun ProgressBarStyle.displayName(): String = when (this) {
    ProgressBarStyle.ROUNDED -> "Rounded"
    ProgressBarStyle.WAVY -> "Wavy"
    ProgressBarStyle.FLAT -> "Flat"
    ProgressBarStyle.SEGMENTED -> "Segmented"
    ProgressBarStyle.DOTS -> "Dots"
    ProgressBarStyle.CAPSULE -> "Thick capsule"
    ProgressBarStyle.SPLIT_MARKER -> "Split marker"
    ProgressBarStyle.WAVEFORM -> "Waveform"
    ProgressBarStyle.SLIM -> "Slim"
    ProgressBarStyle.RIBBON -> "Ribbon"
}

private val DemoWaveform = WaveformData(
    amplitudes = FloatArray(com.tanos.inami.playback.analysis.WAVEFORM_BUCKETS) { index ->
        val base = 0.35f + 0.45f * kotlin.math.abs(kotlin.math.sin(index * 0.23f))
        val accent = if (index % 16 < 3) 0.2f else 0f
        (base + accent).coerceIn(0.1f, 1f)
    },
    loadedFraction = 1f,
)

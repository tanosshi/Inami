package com.tanos.inami.feature.player.ambience

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.ambience.AmbienceStatus
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.cardShapes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmbienceSheet(
    onDismiss: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    viewModel: AmbienceViewModel = hiltViewModel(),
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        AmbiencePanel(
            viewModel = viewModel,
            onOpenSettings = onOpenSettings?.let { open -> { onDismiss(); open() } },
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun AmbiencePanel(
    viewModel: AmbienceViewModel,
    modifier: Modifier = Modifier,
    onOpenSettings: (() -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val available = !state.blockedByDirectOutput

    RevealColumn(modifier, spacing = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Ambience", style = MaterialTheme.typography.headlineSmallEmphasized)
                AnimatedContent(
                    targetState = ambienceStatusText(state, settings),
                    transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                    label = "ambienceStatus",
                ) { text ->
                    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (onOpenSettings != null) {
                InamiTooltip("Ambience settings") {
                    IconButton(
                        onClick = {
                            haptic.quickClick()
                            onOpenSettings()
                        },
                        shapes = IconButtonDefaults.shapes(),
                    ) { Icon(Icons.Rounded.Settings, contentDescription = "Ambience settings") }
                }
            }
            AmbiencePlayButton(on = state.isOn, enabled = available, onClick = viewModel::toggle)
        }

        AnimatedVisibility(
            visible = !available,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = cardShapes.largeIncreased,
            ) {
                Text(
                    "USB DAC direct output sends audio straight to the DAC, so Android can't mix Ambience in. " +
                        "Switch to Android audio output to use it.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        AmbienceSoundGrid(
            selected = state.sound,
            playing = state.status == AmbienceStatus.PLAYING,
            enabled = available,
            onSelect = viewModel::select,
        )

        AmbiencePercentSlider(
            title = "Volume",
            percent = settings.volumePercent,
            enabled = available,
            onChange = viewModel::setVolume,
        )
        AnimatedContent(
            targetState = settings.keepPlayingWithMedia,
            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
            label = "ambienceWithMedia",
        ) { keepPlaying ->
            if (keepPlaying) {
                AmbiencePercentSlider(
                    title = "Volume while media plays",
                    percent = settings.volumeWithMediaPercent,
                    enabled = available,
                    onChange = viewModel::setVolumeWithMedia,
                )
            } else {
                Text(
                    "Ambience pauses while music or videos play.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        AmbienceTimer(
            soundLabel = state.sound?.label,
            endsAtMs = state.timerEndsAtMs,
            on = state.isOn,
            onStart = viewModel::startTimer,
            onCancel = viewModel::cancelTimer,
        )
    }
}

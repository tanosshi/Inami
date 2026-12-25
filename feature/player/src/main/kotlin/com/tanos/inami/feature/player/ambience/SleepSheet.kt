package com.tanos.inami.feature.player.ambience

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.ambience.AmbienceController
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.ModalBottomSheet
import com.tanos.inami.designsystem.component.rememberModalBottomSheetState
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.model.AmbienceSound
import com.tanos.inami.playback.SleepTimerController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
internal class SleepViewModel @Inject constructor(
    private val ambience: AmbienceController,
    private val sleepTimer: SleepTimerController,
    private val settings: SettingsRepository,
    private val player: PlayerController,
) : ViewModel() {
    val musicPlays: StateFlow<Boolean> = player.state.map { it.isPlaying }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), player.state.value.isPlaying)

    val blocked: StateFlow<Boolean> = ambience.state.map { it.blockedByDirectOutput }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ambience.state.value.blockedByDirectOutput)

    /** The sound goes on when the phone locks, which is what someone falling asleep does next. */
    fun start(sound: AmbienceSound, minutes: Int) {
        val duration = minutes * 60_000L
        viewModelScope.launch {
            settings.updateAmbience { it.copy(sound = sound, stopWhenLocked = false) }
            ambience.play(sound)
            ambience.startTimer(duration)
            if (player.state.value.isPlaying) sleepTimer.start(duration)
        }
    }
}

/** A sound and a time in one step, instead of the timer, the lock switch and the sound on three pages. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SleepSheet(onDismiss: () -> Unit) {
    val viewModel: SleepViewModel = hiltViewModel()
    val musicPlays by viewModel.musicPlays.collectAsStateWithLifecycle()
    val blocked by viewModel.blocked.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var sound by rememberSaveable { mutableStateOf(AmbienceSound.RAIN) }
    var minutes by rememberSaveable { mutableIntStateOf(30) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                "Fall asleep to",
                style = MaterialTheme.typography.headlineMediumEmphasized,
                modifier = Modifier.semantics { heading() },
            )
            AmbienceSoundGrid(selected = sound, playing = false, enabled = !blocked, onSelect = { sound = it })
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Fades out after", style = MaterialTheme.typography.titleSmallEmphasized)
                InamiConnectedChoiceGroup(
                    options = SleepMinutes,
                    selected = minutes,
                    onSelect = { minutes = it },
                    label = { if (it < 60) "$it min" else "1 hour" },
                )
            }
            Text(
                when {
                    blocked -> "Sounds can't play while music goes straight to your DAC."
                    musicPlays -> "Your music gets quieter with it and stops at the same time. Locking the phone changes nothing."
                    else -> "Keeps playing when you lock the phone."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val height = ButtonDefaults.MediumContainerHeight
            Button(
                onClick = {
                    haptic.successPulse()
                    viewModel.start(sound, minutes)
                    scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
                },
                enabled = !blocked,
                shapes = buttonShapesFor(height),
                contentPadding = ButtonDefaults.contentPaddingFor(height),
                modifier = Modifier.fillMaxWidth().heightIn(min = height),
            ) { Text("Good night", style = ButtonDefaults.textStyleFor(height)) }
        }
    }
}

private val SleepMinutes = listOf(15, 30, 45, 60)

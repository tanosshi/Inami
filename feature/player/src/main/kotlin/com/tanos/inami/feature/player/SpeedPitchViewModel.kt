package com.tanos.inami.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.ProcessingBypass
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.PlaybackRate
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SpeedPitchUiState(
    val rate: PlaybackRate = PlaybackRate(),
    val songDurationMs: Long = 0L,
    /** Bit-perfect output sends every sample as it is, so nothing can be stretched. */
    val blockedByBitPerfect: Boolean = false,
)

@HiltViewModel
class SpeedPitchViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    playerController: PlayerController,
    processingBypass: ProcessingBypass,
) : ViewModel() {
    /** What the controls show while a change is on its way to the settings. */
    private val draft = MutableStateFlow<PlaybackRate?>(null)
    private var saving: Job? = null

    val state: StateFlow<SpeedPitchUiState> = combine(
        settingsRepository.observeSettings().map { it.playbackRate }.distinctUntilChanged(),
        draft,
        playerController.state.map { it.durationMs }.distinctUntilChanged(),
        processingBypass.active,
    ) { saved, draft, durationMs, blocked ->
        SpeedPitchUiState(draft ?: saved, durationMs, blocked)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpeedPitchUiState())

    /** Heard while the finger still moves, without writing the settings on every step of a drag. */
    fun set(rate: PlaybackRate) {
        draft.value = rate
        saving?.cancel()
        saving = viewModelScope.launch {
            delay(SAVE_DELAY_MS)
            settingsRepository.setPlaybackRate(rate)
            settingsRepository.observeSettings().map { it.playbackRate }.distinctUntilChanged()
                .first { it == rate }
            draft.value = null
        }
    }

    private companion object {
        const val SAVE_DELAY_MS = 120L
    }
}

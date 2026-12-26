package com.tanos.inami.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.DraftedSetting
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.ProcessingBypass
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.PlaybackRate
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class SpeedPitchUiState(
    val rate: PlaybackRate = PlaybackRate(),
    val songDurationMs: Long = 0L,
    /** Bit-perfect output sends every sample as it is, so nothing can be stretched. */
    val blockedByBitPerfect: Boolean = false,
)

@HiltViewModel
class SpeedPitchViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
    playerController: PlayerController,
    processingBypass: ProcessingBypass,
) : ViewModel() {
    private val rate = DraftedSetting(
        scope = viewModelScope,
        saved = settingsRepository.observeSettings().map { it.playbackRate }.distinctUntilChanged(),
        save = settingsRepository::setPlaybackRate,
    )

    val state: StateFlow<SpeedPitchUiState> = combine(
        rate.value,
        playerController.state.map { it.durationMs }.distinctUntilChanged(),
        processingBypass.active,
    ) { rate, durationMs, blocked ->
        SpeedPitchUiState(rate, durationMs, blocked)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpeedPitchUiState())

    /** Heard while the finger still moves, without writing the settings on every step of a drag. */
    fun set(rate: PlaybackRate) = this.rate.set(rate)
}

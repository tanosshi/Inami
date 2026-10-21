package com.tanos.inami.feature.player.ambience

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.ambience.AmbienceController
import com.tanos.inami.ambience.AmbienceState
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AmbienceSettings
import com.tanos.inami.model.AmbienceSound
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AmbienceViewModel @Inject constructor(
    private val controller: AmbienceController,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    val state: StateFlow<AmbienceState> = controller.state

    val settings: StateFlow<AmbienceSettings> = settingsRepository.observeSettings()
        .map { it.ambience }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AmbienceSettings())

    fun toggle() {
        controller.toggleOrOpen()
    }

    fun play() {
        controller.play()
    }

    /** Tapping a sound plays it, like Apple's list: switching while on crossfades to it. */
    fun select(sound: AmbienceSound) {
        controller.select(sound)
        if (!controller.state.value.isOn) controller.play(sound)
    }

    fun setVolume(percent: Int) = controller.setVolume(percent)

    fun setVolumeWithMedia(percent: Int) = controller.setVolumeWithMedia(percent)

    fun startTimer(minutes: Int) = controller.startTimer(minutes * 60_000L)

    fun cancelTimer() = controller.cancelTimer()

    fun update(transform: (AmbienceSettings) -> AmbienceSettings) {
        viewModelScope.launch { settingsRepository.updateAmbience(transform) }
    }
}

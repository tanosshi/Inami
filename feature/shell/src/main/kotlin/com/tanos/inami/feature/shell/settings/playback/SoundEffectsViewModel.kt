package com.tanos.inami.feature.shell.settings.playback

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.DraftedSetting
import com.tanos.inami.data.ProcessingBypass
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.SoundShape
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

internal data class SoundEffectsUiState(
    val shape: SoundShape = SoundShape(),
    val blockedByBitPerfect: Boolean = false,
)

@HiltViewModel
internal class SoundEffectsViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
    processingBypass: ProcessingBypass,
) : ViewModel() {
    private val shape = DraftedSetting(
        scope = viewModelScope,
        saved = settingsRepository.observeSettings().map { it.soundShape }.distinctUntilChanged(),
        save = settingsRepository::setSoundShape,
    )

    val state: StateFlow<SoundEffectsUiState> = combine(shape.value, processingBypass.active, ::SoundEffectsUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SoundEffectsUiState())

    /** Heard while the finger still moves, without writing the settings on every step of a drag. */
    fun set(shape: SoundShape) = this.shape.set(shape)
}

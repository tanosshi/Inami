package com.tanos.inami.feature.shell.settings.playback

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.ProcessingBypass
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.SoundShape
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

internal data class SoundEffectsUiState(
    val shape: SoundShape = SoundShape(),
    val blockedByBitPerfect: Boolean = false,
)

@HiltViewModel
internal class SoundEffectsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    processingBypass: ProcessingBypass,
) : ViewModel() {
    private val saved = settingsRepository.observeSettings().map { it.soundShape }.distinctUntilChanged()

    /** What the controls show while a change is on its way to the settings. */
    private val draft = MutableStateFlow<SoundShape?>(null)
    private var saving: Job? = null

    val state: StateFlow<SoundEffectsUiState> = combine(saved, draft, processingBypass.active) { saved, draft, blocked ->
        SoundEffectsUiState(draft ?: saved, blocked)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SoundEffectsUiState())

    /** Heard while the finger still moves, without writing the settings on every step of a drag. */
    fun set(shape: SoundShape) {
        draft.value = shape
        saving?.cancel()
        saving = viewModelScope.launch {
            delay(SAVE_DELAY_MS)
            settingsRepository.setSoundShape(shape)
            saved.first { it == shape }
            draft.value = null
        }
    }

    private companion object {
        const val SAVE_DELAY_MS = 120L
    }
}

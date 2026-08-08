package com.tanos.inami.feature.shell.settings.equalizer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.EqualizerRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.BuiltInEqualizerPresets
import com.tanos.inami.model.EqualizerAppSettings
import com.tanos.inami.model.EqualizerBand
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.EqualizerPresetSource
import com.tanos.inami.model.EqualizerUiMode
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class EqualizerUiState(
    val loading: Boolean = true,
    val settings: EqualizerAppSettings = EqualizerAppSettings(),
    val activePreset: EqualizerPreset = BuiltInEqualizerPresets.flat,
    val presets: List<EqualizerPreset> = BuiltInEqualizerPresets.all,
    val errorMessage: String? = null,
)

@HiltViewModel
class EqualizerViewModel @Inject constructor(
    private val repository: EqualizerRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    private val actionError = MutableStateFlow<String?>(null)
    private val contentState = combine(
        repository.state,
        repository.presets,
        settingsRepository.observeSettings(),
    ) { state, presets, settings ->
        EqualizerUiState(
            loading = false,
            settings = settings.equalizer,
            activePreset = state.activePreset,
            presets = presets,
            errorMessage = if (state.activePresetMissing) {
                "The selected preset could not be loaded. Flat was restored."
            } else {
                null
            },
        )
    }
    val uiState = combine(contentState, actionError) { state, error ->
        state.copy(errorMessage = error ?: state.errorMessage)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = EqualizerUiState(),
    )

    fun setEnabled(enabled: Boolean) = launchAction { repository.setEnabled(enabled) }

    fun activatePreset(id: String) = launchAction { repository.activatePreset(id) }

    fun setUiMode(mode: EqualizerUiMode) = updateSettings { copy(uiMode = mode) }

    fun setAnalyzerEnabled(enabled: Boolean) = updateSettings { copy(analyzerEnabled = enabled) }

    fun setLevelMatchEnabled(enabled: Boolean) = updateSettings { copy(levelMatchEnabled = enabled) }

    fun updateBand(bandId: String, transform: (EqualizerBand) -> EqualizerBand) {
        launchAction {
            val current = uiState.value.activePreset
            val edited = current.copy(
                bands = current.bands.map { band -> if (band.id == bandId) transform(band) else band },
            )
            if (BuiltInEqualizerPresets.find(current.id) != null) {
                val fork = edited.copy(
                    id = "user:${UUID.randomUUID()}",
                    name = "${current.name} custom",
                )
                repository.savePreset(fork, EqualizerPresetSource.FORKED_BUILTIN)
                repository.activatePreset(fork.id)
            } else {
                repository.savePreset(edited)
            }
        }
    }

    private fun updateSettings(transform: EqualizerAppSettings.() -> EqualizerAppSettings) {
        launchAction { settingsRepository.setEqualizer(uiState.value.settings.transform()) }
    }

    private fun launchAction(block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { block() }
                .onSuccess { actionError.value = null }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    actionError.value = error.message ?: "Equalizer change failed"
                }
        }
    }
}

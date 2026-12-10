package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.LibraryDisplaySettings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class LibraryDisplaySettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    /** Null until the saved value is read, so switches never flash their default. */
    val display: StateFlow<LibraryDisplaySettings?> = settingsRepository.observeSettings()
        .map { it.libraryDisplay }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val recycleBinRetentionDays: StateFlow<Int?> = settingsRepository.observeSettings()
        .map { it.recycleBinRetentionDays }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun update(transform: (LibraryDisplaySettings) -> LibraryDisplaySettings) {
        viewModelScope.launch { settingsRepository.updateLibraryDisplay(transform) }
    }

    fun setRecycleBinRetentionDays(days: Int) {
        viewModelScope.launch { settingsRepository.setRecycleBinRetentionDays(days) }
    }
}

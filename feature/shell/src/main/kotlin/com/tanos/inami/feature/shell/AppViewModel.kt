package com.tanos.inami.feature.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AppSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    init {
        libraryRepository.startWatchingForChanges()
        viewModelScope.launch { libraryRepository.refreshOnLaunch() }
    }

    val settings: StateFlow<AppSettings> =
        settingsRepository.observeSettings()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = AppSettings(),
            )
}

package com.tanos.inami.feature.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ScanSource
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

@HiltViewModel
class AppViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
    private val libraryRepository: Lazy<LibraryRepository>,
) : ViewModel() {

    private val libraryInitializationStarted = AtomicBoolean(false)

    val settings: StateFlow<AppSettings> =
        settingsRepository.observeSettings()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = AppSettings(),
            )

    fun onFirstFrameRendered() {
        if (!libraryInitializationStarted.compareAndSet(false, true)) return
        viewModelScope.launch {
            libraryRepository.get().apply {
                startWatchingForChanges()
                refreshOnLaunch()
            }
        }
    }

    fun onAudioPermissionGranted() {
        viewModelScope.launch {
            libraryRepository.get().rescan(ScanSource.MEDIA_STORE)
        }
    }
}

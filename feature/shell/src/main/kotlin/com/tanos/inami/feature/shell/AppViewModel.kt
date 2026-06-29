package com.tanos.inami.feature.shell

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CrossSyncTrigger
import com.tanos.inami.model.ScanSource
import com.tanos.inami.model.SyncProvider
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

@HiltViewModel
class AppViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val libraryRepository: Lazy<LibraryRepository>,
    private val crossSyncRepository: Lazy<CrossSyncRepository>,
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
            runCatching {
                libraryRepository.get().apply {
                    startWatchingForChanges()
                    refreshOnLaunch()
                }
            }.onFailure { error ->
                Log.e(TAG, "Library startup refresh failed", error)
            }
            runCatching {
                val current = settingsRepository.observeSettings().first()
                if (
                    current.crossSyncEnabled &&
                    current.crossSyncTrigger == CrossSyncTrigger.ON_LAUNCH &&
                    SyncProvider.YOUTUBE_MUSIC in current.crossSyncProviders
                ) {
                    crossSyncRepository.get().syncYouTubeMusic(current.crossSyncStrategy)
                        .onFailure { error -> Log.w(TAG, "YouTube Music cross-sync on launch failed", error) }
                }
            }.onFailure { error ->
                Log.w(TAG, "Cross-sync startup check failed", error)
            }
        }
    }

    fun onAudioPermissionGranted() {
        viewModelScope.launch {
            runCatching { libraryRepository.get().rescan(ScanSource.MEDIA_STORE) }
                .onFailure { error -> Log.e(TAG, "Permission-triggered library scan failed", error) }
        }
    }

    private companion object {
        const val TAG = "AppViewModel"
    }
}

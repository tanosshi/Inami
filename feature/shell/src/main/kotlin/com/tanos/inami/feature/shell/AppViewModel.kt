package com.tanos.inami.feature.shell

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CrossSyncTrigger
import com.tanos.inami.model.ScanSource
import com.tanos.inami.model.SyncProvider
import dagger.Lazy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

@HiltViewModel
class AppViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val libraryRepository: Lazy<LibraryRepository>,
    private val crossSyncRepository: Lazy<CrossSyncRepository>,
    private val youtubeMusicRepository: Lazy<YouTubeMusicRepository>,
) : ViewModel() {

    private val libraryInitializationStarted = AtomicBoolean(false)

    val settings: StateFlow<AppSettings?> =
        settingsRepository.observeSettings()
            .map<AppSettings, AppSettings?> { it }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = null,
            )

    fun onFirstFrameRendered() {
        if (!libraryInitializationStarted.compareAndSet(false, true)) return
        viewModelScope.launch {
            supervisorScope {
                launch {
                    try {
                        libraryRepository.get().apply {
                            startWatchingForChanges()
                            refreshOnLaunch()
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Log.e(TAG, "Library startup refresh failed", error)
                    }
                }
                launch {
                    val current = try {
                        settingsRepository.observeSettings().first()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Log.w(TAG, "Startup settings snapshot failed", error)
                        return@launch
                    }
                    launch {
                        if (
                            current.crossSyncEnabled &&
                            current.crossSyncTrigger == CrossSyncTrigger.ON_LAUNCH &&
                            SyncProvider.YOUTUBE_MUSIC in current.crossSyncProviders
                        ) {
                            runOptionalStartupTask("YouTube Music cross-sync") {
                                crossSyncRepository.get()
                                    .syncYouTubeMusic(current.crossSyncStrategy, current.crossSyncMethod)
                                    .onFailure { error ->
                                        Log.w(TAG, "YouTube Music cross-sync on launch failed", error)
                                    }
                            }
                        }
                    }
                    launch {
                        if (current.streamingEnabled) {
                            runOptionalStartupTask("Playlist track cache warm-up") {
                                youtubeMusicRepository.get().warmPlaylistTracksCache()
                            }
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(STREAMING_CACHE_CHECK_INTERVAL_MS)
                runCatching {
                    val current = settingsRepository.observeSettings().first()
                    youtubeMusicRepository.get().onStreamingEngineState(current.streamingEnabled)
                }.onFailure { error ->
                    Log.w(TAG, "Streaming engine cache check failed", error)
                }
            }
        }
    }

    private suspend fun runOptionalStartupTask(
        taskName: String,
        block: suspend () -> Unit,
    ) {
        try {
            val completed = withTimeoutOrNull(OPTIONAL_STARTUP_TIMEOUT_MS) {
                block()
                true
            }
            if (completed == null) Log.w(TAG, "$taskName timed out")
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "$taskName failed", error)
        }
    }

    fun onAudioPermissionGranted() {
        viewModelScope.launch {
            runCatching {
                // Record the flip first so the resume check doesn't enqueue a duplicate scan.
                libraryRepository.get().onAudioPermissionState(granted = true)
                libraryRepository.get().rescan(ScanSource.MEDIA_STORE)
            }.onFailure { error -> Log.e(TAG, "Permission-triggered library scan failed", error) }
        }
    }

    /** Called from ON_RESUME with the current audio-permission state (detects grants/revokes made in system settings). */
    fun onAudioPermissionResumeCheck(granted: Boolean) {
        viewModelScope.launch {
            runCatching { libraryRepository.get().onAudioPermissionState(granted) }
                .onFailure { error -> Log.e(TAG, "Permission resume check failed", error) }
        }
    }

    private companion object {
        const val TAG = "AppViewModel"
        const val OPTIONAL_STARTUP_TIMEOUT_MS = 15_000L
        const val STREAMING_CACHE_CHECK_INTERVAL_MS = 60 * 60 * 1_000L
    }
}

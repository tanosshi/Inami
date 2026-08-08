package com.tanos.inami.playback.audio.equalizer

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.EqualizerRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@Singleton
class EqualizerPlaybackBridge @Inject constructor(
    repository: EqualizerRepository,
    runtime: EqualizerRuntime,
    @ApplicationScope scope: CoroutineScope,
) {
    init {
        scope.launch {
            repository.state
                .distinctUntilChanged()
                .collect { state -> runtime.submit(state.activePreset, state.enabled) }
        }
    }
}

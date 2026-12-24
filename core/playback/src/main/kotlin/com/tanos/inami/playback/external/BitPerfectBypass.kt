package com.tanos.inami.playback.external

import com.tanos.inami.data.ProcessingBypass
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Singleton
class BitPerfectBypass @Inject constructor(coordinator: ExternalAudioOutputCoordinator) : ProcessingBypass {
    override val active: Flow<Boolean> = coordinator.snapshot
        .map { ExternalAudioRouting.bypassesProcessing(it.appSettings.externalAudio, it.externalState, it.session) }
        .distinctUntilChanged()
}

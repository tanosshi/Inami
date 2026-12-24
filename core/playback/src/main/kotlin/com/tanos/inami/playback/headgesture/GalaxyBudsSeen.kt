package com.tanos.inami.playback.headgesture

import com.tanos.inami.data.PhoneMemory
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.playback.audio.AndroidOutputKind
import com.tanos.inami.playback.audio.AndroidOutputRoute
import com.tanos.inami.playback.audio.AndroidOutputRouteMonitor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import javax.inject.Inject
import javax.inject.Singleton

/** Whether Galaxy Buds ever played music from this phone. Only looked for while somebody asks, and never again after that. */
@Singleton
class GalaxyBudsSeen @Inject constructor(
    private val memory: PhoneMemory,
    private val outputs: AndroidOutputRouteMonitor,
    private val settings: SettingsRepository,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    val seen: Flow<Boolean> = memory.galaxyBudsSeen.transformLatest { known ->
        emit(known)
        if (known) return@transformLatest
        combine(
            outputs.path.map { it.route.isGalaxyBuds },
            settings.observeSettings().map { it.headGestures.budsAddress != null },
        ) { playing, chosen -> playing || chosen }.first { it }
        memory.sawGalaxyBuds()
    }
}

internal val AndroidOutputRoute.isGalaxyBuds: Boolean
    get() = kind == AndroidOutputKind.BLUETOOTH && name.contains("Galaxy Buds", ignoreCase = true)

package com.tanos.inami.data.metadata

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.EnricherBehavior
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Singleton
class EnricherBehaviorHolder @Inject constructor(
    settingsRepository: SettingsRepository,
    @ApplicationScope scope: CoroutineScope,
) {
    @Volatile
    var current: EnricherBehavior = EnricherBehavior()
        private set

    init {
        scope.launch {
            settingsRepository.observeSettings()
                .map { it.enricherBehavior }
                .distinctUntilChanged()
                .collect { current = it }
        }
    }
}

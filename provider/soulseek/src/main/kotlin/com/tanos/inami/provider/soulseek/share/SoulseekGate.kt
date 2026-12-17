package com.tanos.inami.provider.soulseek.share

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.UserFacingException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SoulseekGate @Inject constructor(
    private val index: SoulseekShareIndex,
    private val settings: SoulseekShareSettings,
    @param:ApplicationScope scope: CoroutineScope,
) {
    val open: StateFlow<Boolean> = combine(index.state, settings.config) { share, config ->
        config.sharingEnabled && share.meetsMinimum
    }.stateIn(scope, SharingStarted.Eagerly, isOpen())

    fun isOpen(): Boolean = settings.config.value.sharingEnabled && index.state.value.meetsMinimum

    fun require() {
        if (!isOpen()) throw UserFacingException(LOCKED_MESSAGE)
    }

    companion object {
        const val LOCKED_MESSAGE = "Share at least ${ShareState.MIN_SHARED_FILES} files to use Soulseek"
    }
}

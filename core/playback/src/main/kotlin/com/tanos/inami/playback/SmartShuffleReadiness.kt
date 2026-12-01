package com.tanos.inami.playback

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * True while Smart Shuffle is still building the order for the queue that just started. The queue list shows a
 * loading state meanwhile, so a queue that is about to be ordered is never shown half-made.
 */
@Singleton
class SmartShuffleReadiness @Inject constructor() {
    private val preparingState = MutableStateFlow(false)
    val preparing: StateFlow<Boolean> = preparingState.asStateFlow()

    internal fun setPreparing(value: Boolean) {
        preparingState.value = value
    }
}

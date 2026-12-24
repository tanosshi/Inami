package com.tanos.inami.data

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Short messages from work that has no screen of its own; the app shows them wherever the person is. */
@Singleton
class UserMessages @Inject constructor() {
    private val channel = Channel<String>(capacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val flow: Flow<String> = channel.receiveAsFlow()

    fun show(message: String) {
        channel.trySend(message)
    }
}

package com.tanos.inami.common

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow


suspend inline fun <T> runCatchingResult(crossinline block: suspend () -> T): InamiResult<T> =
    try {
        InamiResult.Success(block())
    } catch (t: Throwable) {
        InamiResult.Error(t)
    }

class EventBus<T> {
    private val _events = MutableSharedFlow<T>(replay = 0, extraBufferCapacity = 16)
    val events: SharedFlow<T> = _events.asSharedFlow()

    fun tryEmit(event: T): Boolean = _events.tryEmit(event)

    suspend fun emit(event: T) = _events.emit(event)
}

typealias ResultFlow<T> = Flow<InamiResult<T>>

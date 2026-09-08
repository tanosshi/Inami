package com.tanos.inami.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** Serializes native calls without blocking callers or accumulating obsolete commands. */
internal class DesktopPlaybackWorker(
    val dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1),
    private val onFailure: (Throwable) -> Unit = {},
) {
    private val lock = Any()
    private val pending = linkedMapOf<String, () -> Unit>()
    private val wakeup = Channel<Unit>(Channel.CONFLATED)
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private var closing = false
    private var cleanup: () -> Unit = {}

    init {
        scope.launch {
            try {
                for (signal in wakeup) {
                    while (true) {
                        val action = synchronized(lock) {
                            if (closing) null else pending.entries.firstOrNull()?.let {
                                pending.remove(it.key)
                                it.value
                            }
                        } ?: break
                        runCatching(action).onFailure(onFailure)
                    }
                    if (synchronized(lock) { closing }) break
                }
            } finally {
                try { cleanup() } finally { scope.cancel() }
            }
        }
    }

    fun post(key: String, action: () -> Unit) = synchronized(lock) {
        if (!closing) {
            pending[key] = action
            com.tanos.inami.platform.traceInteraction("native-queue ${pending.size}")
            wakeup.trySend(Unit)
        }
        Unit
    }

    fun close(cleanup: () -> Unit = {}) = synchronized(lock) {
        if (!closing) {
            closing = true
            this.cleanup = cleanup
            pending.clear()
            wakeup.trySend(Unit)
            wakeup.close()
        }
    }

    internal val pendingCount: Int get() = synchronized(lock) { pending.size }
}

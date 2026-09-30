package com.tanos.inami.remote.server.events

import com.tanos.inami.remote.protocol.*
import kotlinx.coroutines.channels.Channel

/** Bounded structural queue plus one replaceable position; terminal events take priority. */
internal class HostEventOutbox(private val capacity: Int = 128) {
    init { require(capacity >= 2) }
    private val structural = ArrayDeque<RemoteEventEnvelope>()
    private var position: RemoteEventEnvelope? = null
    private var terminal = false
    private val changed = Channel<Unit>(Channel.CONFLATED)

    @Synchronized fun offer(event: RemoteEventEnvelope) {
        if (terminal) return
        when (event.type) {
            RemoteEventTypes.AUTH_REVOKED, RemoteEventTypes.SERVER_SHUTDOWN -> {
                structural.clear(); position = null; terminal = true
                structural.addLast(event)
            }
            RemoteEventTypes.PLAYBACK_POSITION -> position = event
            else -> {
                if (event.type == RemoteEventTypes.PERMISSIONS_CHANGED) {
                    structural.clear(); position = null
                }
                if (structural.size >= capacity) {
                    structural.clear()
                    structural.addLast(RemoteEventEnvelope(RemoteEventTypes.RESYNC_REQUIRED))
                }
                structural.addLast(event)
                if (event.type in setOf(RemoteEventTypes.PLAYBACK_STATE, RemoteEventTypes.PLAYBACK_TRACK_CHANGED))
                    position = null
            }
        }
        changed.trySend(Unit)
    }

    @Synchronized internal fun take(): RemoteEventEnvelope? =
        if (structural.isNotEmpty()) structural.removeFirst() else position.also { position = null }

    suspend fun receive(): RemoteEventEnvelope {
        while (true) {
            take()?.let { return it }
            changed.receive()
        }
    }

    @Synchronized internal fun size(): Int = structural.size + if (position == null) 0 else 1
}

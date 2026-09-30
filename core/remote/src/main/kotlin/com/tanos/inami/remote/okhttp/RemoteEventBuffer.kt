package com.tanos.inami.remote.okhttp

import com.tanos.inami.remote.protocol.RemoteEventEnvelope
import com.tanos.inami.remote.protocol.RemoteEventTypes
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Single session consumer. Position is replaceable; structural loss forces an authoritative resync. */
internal class RemoteEventBuffer(private val capacity: Int = 128) {
    init { require(capacity >= 2) }
    private val structural = ArrayDeque<RemoteEventEnvelope>()
    private var position: RemoteEventEnvelope? = null
    private val changed = Channel<Unit>(Channel.CONFLATED)
    val events: Flow<RemoteEventEnvelope> = flow {
        for (ignored in changed) {
            while (true) emit(take() ?: break)
        }
    }

    @Synchronized fun offer(event: RemoteEventEnvelope) {
        if (event.type == RemoteEventTypes.PLAYBACK_POSITION) {
            position = event
        } else {
            if (structural.size >= capacity) {
                structural.clear()
                structural.addLast(RemoteEventEnvelope(RemoteEventTypes.RESYNC_REQUIRED))
            }
            structural.addLast(event)
            // An old position must not follow a new track/state snapshot.
            if (event.type == RemoteEventTypes.PLAYBACK_TRACK_CHANGED || event.type == RemoteEventTypes.PLAYBACK_STATE)
                position = null
        }
        changed.trySend(Unit)
    }

    @Synchronized internal fun take(): RemoteEventEnvelope? =
        if (structural.isNotEmpty()) structural.removeFirst() else position.also { position = null }

    @Synchronized fun clear() { structural.clear(); position = null }
}

package com.tanos.inami.remote.okhttp

import com.tanos.inami.remote.protocol.RemoteEventEnvelope
import com.tanos.inami.remote.protocol.RemoteEventTypes
import org.junit.Assert.*
import org.junit.Test

class RemoteEventBufferTest {
    @Test fun positionFloodConflatesWithoutLosingStructuralEvents() {
        val buffer = RemoteEventBuffer(4)
        buffer.offer(RemoteEventEnvelope(RemoteEventTypes.QUEUE_CHANGED, 1))
        repeat(10_000) { buffer.offer(RemoteEventEnvelope(RemoteEventTypes.PLAYBACK_POSITION, it.toLong())) }
        buffer.offer(RemoteEventEnvelope(RemoteEventTypes.PLAYLIST_CHANGED, 2))
        assertEquals(RemoteEventTypes.QUEUE_CHANGED, buffer.take()!!.type)
        assertEquals(RemoteEventTypes.PLAYLIST_CHANGED, buffer.take()!!.type)
        assertEquals(9999L, buffer.take()!!.revision)
        assertNull(buffer.take())
    }
    @Test fun structuralOverflowSignalsResyncAndKeepsRevocation() {
        val buffer = RemoteEventBuffer(2)
        buffer.offer(RemoteEventEnvelope(RemoteEventTypes.SONG_CHANGED))
        buffer.offer(RemoteEventEnvelope(RemoteEventTypes.PLAYLIST_CHANGED))
        buffer.offer(RemoteEventEnvelope(RemoteEventTypes.AUTH_REVOKED))
        assertEquals(RemoteEventTypes.RESYNC_REQUIRED, buffer.take()!!.type)
        assertEquals(RemoteEventTypes.AUTH_REVOKED, buffer.take()!!.type)
        assertNull(buffer.take())
    }
    @Test fun trackChangeClearsOldPositionAndDisconnectClearsAll() {
        val buffer = RemoteEventBuffer()
        buffer.offer(RemoteEventEnvelope(RemoteEventTypes.PLAYBACK_POSITION))
        buffer.offer(RemoteEventEnvelope(RemoteEventTypes.PLAYBACK_TRACK_CHANGED))
        assertEquals(RemoteEventTypes.PLAYBACK_TRACK_CHANGED, buffer.take()!!.type)
        assertNull(buffer.take())
        buffer.offer(RemoteEventEnvelope(RemoteEventTypes.SONG_CHANGED))
        buffer.clear()
        assertNull(buffer.take())
    }
}

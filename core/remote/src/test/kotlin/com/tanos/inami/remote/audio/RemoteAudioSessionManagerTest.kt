package com.tanos.inami.remote.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteAudioSessionManagerTest {
    private var now = 1_000L
    private val manager = RemoteAudioSessionManager(
        clockMs = { now },
        idleTimeoutMs = 100L,
        maximumLifetimeMs = 500L,
    )

    @Test
    fun `session is bound to client and uses opaque id`() {
        val session = manager.create("client-a", "song-1", "rev-1", RemoteAudioSessionMode.STREAM)

        assertNotEquals("song-1", session.id)
        assertTrue(manager.authorize(session.id, "client-a") is RemoteAudioSessionAccess.Granted)
        assertEquals(RemoteAudioSessionAccess.WrongClient, manager.authorize(session.id, "client-b"))
    }

    @Test
    fun `idle session expires and is removed`() {
        val session = manager.create("client-a", "song-1", "rev-1", RemoteAudioSessionMode.STREAM)
        now += 100L

        assertEquals(RemoteAudioSessionAccess.Expired, manager.authorize(session.id, "client-a"))
        assertEquals(RemoteAudioSessionAccess.NotFound, manager.authorize(session.id, "client-a"))
    }

    @Test
    fun `authorized access refreshes idle timeout but not maximum lifetime`() {
        val session = manager.create("client-a", "song-1", "rev-1", RemoteAudioSessionMode.STREAM)
        repeat(4) {
            now += 90L
            assertTrue(manager.authorize(session.id, "client-a") is RemoteAudioSessionAccess.Granted)
        }
        now = session.createdAtMs + 500L

        assertEquals(RemoteAudioSessionAccess.Expired, manager.authorize(session.id, "client-a"))
    }

    @Test
    fun `revoking client removes all of its sessions only`() {
        manager.create("client-a", "song-1", "rev-1", RemoteAudioSessionMode.STREAM)
        manager.create("client-a", "song-2", "rev-1", RemoteAudioSessionMode.DOWNLOAD)
        manager.create("client-b", "song-3", "rev-1", RemoteAudioSessionMode.STREAM)

        assertEquals(2, manager.revokeClient("client-a"))
        assertEquals(1, manager.activeSessionCount())
    }
}

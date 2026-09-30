package com.tanos.inami.remote.ui

import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.session.BackendKey
import com.tanos.inami.remote.session.InamiDevice
import com.tanos.inami.remote.session.InamiDeviceStatus
import com.tanos.inami.remote.session.InamiSession
import com.tanos.inami.remote.session.InamiSessionFailure
import com.tanos.inami.remote.sync.RemoteSyncCollection
import com.tanos.inami.remote.sync.RemoteSyncProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemoteUiTextTest {
    private val galaxy = InamiDevice("host-galaxy", "Galaxy S24+", "ANDROID", paired = true, status = InamiDeviceStatus.CONNECTED)
    private val local = InamiSession.Local(BackendKey.Local("this-pc"))
    private val connected = InamiSession.RemoteConnected(galaxy)

    @Test
    fun targetLabelOnlyForRemoteSessions() {
        assertNull(RemoteUiText.targetLabel(local))
        assertEquals("Galaxy S24+ · Remote", RemoteUiText.targetLabel(connected))
        assertEquals("Galaxy S24+ · Remote", RemoteUiText.targetLabel(InamiSession.RemoteReconnecting(galaxy, attempt = 2)))
    }

    @Test
    fun syncStatusFollowsTheSessionAndProgress() {
        val initial = RemoteSyncProgress.Snapshot(RemoteSyncCollection.SONGS, loaded = 250, total = 1_000, initial = true)
        assertEquals("Syncing Galaxy S24+… Songs 250 / 1000", RemoteUiText.syncStatus(connected, initial))
        assertEquals(0.25f, RemoteUiText.syncFraction(connected, initial))
        assertEquals(
            "Syncing Galaxy S24+… Albums 40",
            RemoteUiText.syncStatus(connected, RemoteSyncProgress.Snapshot(RemoteSyncCollection.ALBUMS, 40, total = null, initial = true)),
        )
        assertEquals(
            "Updating remote library…",
            RemoteUiText.syncStatus(connected, RemoteSyncProgress.Snapshot(RemoteSyncCollection.SONGS, 10, 20, initial = false)),
        )
        assertNull(RemoteUiText.syncStatus(connected, RemoteSyncProgress.Delta(applied = 3, toRevision = 9)))
        assertNull(RemoteUiText.syncStatus(connected, RemoteSyncProgress.Idle))
        assertEquals("Galaxy S24+ is offline", RemoteUiText.syncStatus(connected, RemoteSyncProgress.Failed(RemoteErrorCode.HOST_OFFLINE)))
        assertEquals("Offline · Showing cached library", RemoteUiText.syncStatus(InamiSession.RemoteOfflineCache(galaxy), RemoteSyncProgress.Idle))
        assertEquals("Reconnecting to Galaxy S24+…", RemoteUiText.syncStatus(InamiSession.RemoteReconnecting(galaxy, 1), RemoteSyncProgress.Idle))
        assertNull(RemoteUiText.syncStatus(local, initial))
        assertNull(RemoteUiText.syncStatus(InamiSession.ConnectionFailed(galaxy, InamiSessionFailure.HOST_OFFLINE), initial))
        assertNull(RemoteUiText.syncFraction(InamiSession.RemoteOfflineCache(galaxy), initial))
    }

    @Test
    fun relativeTimes() {
        val now = 1_000_000_000L
        assertEquals("Never", RemoteUiText.ago(null, now))
        assertEquals("just now", RemoteUiText.ago(now - 20_000, now))
        assertEquals("just now", RemoteUiText.ago(now + 60_000, now))
        assertEquals("5 min ago", RemoteUiText.ago(now - 5 * 60_000, now))
        assertEquals("3 h ago", RemoteUiText.ago(now - 3 * 3_600_000, now))
        assertEquals("yesterday", RemoteUiText.ago(now - 30 * 3_600_000L, now))
        assertEquals("4 days ago", RemoteUiText.ago(now - 4 * 86_400_000L, now))
    }

    @Test
    fun accessPlatformAndCode() {
        assertEquals("No access", RemoteUiText.access(RemoteCapabilities()))
        assertEquals("Playback only", RemoteUiText.access(RemoteCapabilities(playback = true, queueEditing = true)))
        assertEquals("Library", RemoteUiText.access(RemoteCapabilities(playback = true, libraryBrowsing = true)))
        assertEquals("Library & playlists", RemoteUiText.access(RemoteCapabilities(libraryBrowsing = true, playlistBrowsing = true)))
        assertEquals("Android", RemoteUiText.platform("ANDROID"))
        assertEquals("Windows", RemoteUiText.platform("windows"))
        assertEquals("Inami device", RemoteUiText.platform("UNKNOWN"))
        assertEquals("381 294", RemoteUiText.pairingCode("381294"))
    }
}

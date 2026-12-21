package com.tanos.inami.feature.shell.settings

import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.CrossSyncStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class CrossSyncWorkflowTest {
    private val link = CrossSyncPlaylistLink(1, "remote", 1, lastSyncedAtSec = 1)

    private fun phase(
        enabled: Boolean = true,
        connected: Boolean = true,
        links: List<CrossSyncPlaylistLink> = listOf(link),
        status: CrossSyncStatus = CrossSyncStatus(),
        openSongs: Map<Long, Int> = emptyMap(),
    ) = playlistSyncHub(enabled, connected, links, status, openSongs).phase

    @Test
    fun `what blocks sync comes before how it went`() {
        val failed = CrossSyncStatus(failures = mapOf(1L to "x"))
        assertEquals(PlaylistSyncHubPhase.OFF, phase(enabled = false, connected = false, status = failed))
        assertEquals(PlaylistSyncHubPhase.DISCONNECTED, phase(connected = false, status = failed))
        assertEquals(PlaylistSyncHubPhase.EMPTY, phase(links = emptyList()))
    }

    @Test
    fun `followed playlists sync without an account`() {
        assertEquals(PlaylistSyncHubPhase.READY, phase(connected = false, links = listOf(link.copy(followOnly = true))))
    }

    @Test
    fun `running, failed, open and ready states differ`() {
        assertEquals(PlaylistSyncHubPhase.SYNCING, phase(status = CrossSyncStatus(syncing = setOf(1), total = 1)))
        assertEquals(PlaylistSyncHubPhase.FAILED, phase(status = CrossSyncStatus(failures = mapOf(1L to "x")), openSongs = mapOf(1L to 2)))
        assertEquals(PlaylistSyncHubPhase.NEEDS_ANSWER, phase(openSongs = mapOf(1L to 2)))
        assertEquals(PlaylistSyncHubPhase.READY, phase(status = CrossSyncStatus(failures = mapOf(9L to "unlinked"))))
    }
}

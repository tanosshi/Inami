package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.YouTubeMusicPlaylist
import com.tanos.inami.data.PendingCrossSyncState
import com.tanos.inami.data.PendingPlaylistTrack
import com.tanos.inami.data.PlaylistOnlineRow
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistRowsTest {
    @Test
    fun `a downloaded song takes the place of its online row`() {
        val plan = plan(members = listOf(1), rows = listOf(online("a"), online("b", 1), online("c")))
        assertEquals(listOf("online_a", "local_1", "online_c"), plan.keys())
    }

    @Test
    fun `a song whose file is gone is online again in the same place`() {
        val rows = listOf(online("a", 1), online("b", 2))
        val plan = plan(members = listOf(1, 2), unavailable = setOf(1), rows = rows)
        assertEquals(listOf("online_a", "local_2"), plan.keys())
        assertEquals(listOf(2L), plan.songs.map { it.id })
        assertEquals(listOf("local_1", "local_2"), plan(listOf(1, 2), setOf(1), rows, showOnline = false).keys())
    }

    @Test
    fun `without shared songs a synced list leads and own online songs trail`() {
        assertEquals(
            listOf("online_a", "local_1", "online_x"),
            plan(members = listOf(1), rows = listOf(online("a"), online("x", linked = false))).keys(),
        )
    }

    @Test
    fun `running downloads show with online songs hidden, cancelled ones do not`() {
        val pending = mapOf("a" to pending("a", PendingCrossSyncState.ACTIVE), "b" to pending("b", PendingCrossSyncState.CANCELLED))
        val rows = listOf(online("a"), online("b"))
        val hidden = plan(emptyList(), rows = rows, pending = pending, showOnline = false).rows
        assertTrue(hidden.single() is PlaylistDisplayRow.Pending)
        val shown = plan(emptyList(), rows = rows, pending = pending).rows
        assertTrue(shown[1] is PlaylistDisplayRow.Online)
    }

    @Test
    fun `every song appears exactly once`() {
        val rows = listOf(online("a", 3), online("b"), online("c", 1), online("d", 9), online("e", 2))
        val keys = plan(members = listOf(1, 2, 3), unavailable = setOf(2), rows = rows).keys()
        assertEquals(keys.distinct(), keys)
        assertEquals(setOf("local_1", "local_3", "online_b", "online_d", "online_e"), keys.toSet())
    }

    @Test
    fun `files and online songs move alike in a synced playlist`() {
        val plan = plan(members = listOf(1, 2), rows = listOf(online("a", 1), online("b"), online("c", 2)))
        val moved = PlaylistDetailState(rows = plan.rows, tracks = plan.songs).withRowMoved(2, 0)
        assertEquals(listOf("local_2", "local_1", "online_b"), moved.rows.map { it.key })
        assertEquals(listOf(2L, 1L), moved.tracks.map { it.id })
        assertEquals(listOf(0, 1), moved.rows.filterIsInstance<PlaylistDisplayRow.Local>().map { it.localIndex })
        assertTrue(moved.isReordering)
        assertEquals(moved, moved.withRowMoved(0, 9))
    }

    @Test
    fun `songs can be dragged only while they lead the list`() {
        assertTrue(plan(listOf(1, 2), rows = listOf(online("x", linked = false))).let { it.rows.songsLead(it.songs.size) })
        assertFalse(plan(listOf(1, 2), rows = listOf(online("a", 1), online("b"))).let { it.rows.songsLead(it.songs.size) })
        assertFalse(emptyList<PlaylistDisplayRow>().songsLead(0))
    }

    @Test
    fun `a drag keeps songs that are not shown in their place`() {
        assertEquals(listOf(3L, 9L, 1L, 2L), mergeReorder(listOf(1, 9, 2, 3), listOf(3, 1, 2)))
    }

    @Test
    fun `offline summary counts saved, running and failed songs`() {
        val pending = mapOf("b" to pending("b", PendingCrossSyncState.ACTIVE), "c" to pending("c", PendingCrossSyncState.FAILED))
        val plan = plan(listOf(1), rows = listOf(online("a", 1), online("b"), online("c"), online("d")), pending = pending)
        val ui = checkNotNull(playlistOfflineUi(plan.rows, savedRows = 1, link = null))
        assertEquals(listOf(4, 1, 1, 1), listOf(ui.total, ui.saved, ui.active, ui.failed))
        assertEquals("1 of 4 on this phone, 1 downloading", ui.statusText())
        assertEquals(null, playlistOfflineUi(plan(listOf(1), rows = emptyList()).rows, savedRows = 0, link = null))
    }

    @Test
    fun `only a complete one-time download is finished`() {
        val once = PlaylistOfflineUi(total = 2, saved = 2, active = 0, failed = 0, canKeepOffline = false, keepsOffline = false)
        assertEquals(true, once.isFinishedDownload)
        assertEquals(false, once.copy(saved = 1).isFinishedDownload)
        assertEquals(false, once.copy(preparing = true).isFinishedDownload)
        assertEquals(false, once.copy(canKeepOffline = true, keepsOffline = true).isFinishedDownload)
    }

    @Test
    fun `the cover keeps its songs in place while they download`() {
        val art = listOf("a", "b", "c", "d").map { online(it).run { copy(track = track.copy(thumbnailUrl = "art-$it")) } }
        val before = plan(emptyList(), rows = art).rows
        val during = before.map { row ->
            val track = (row as PlaylistDisplayRow.Online).track
            PlaylistDisplayRow.Pending(
                PendingPlaylistTrackItem(PendingPlaylistTrack(7, track, "d-${track.sourceId}", 0, 0), DownloadState.Queued),
            )
        }
        assertEquals(listOf("art-a", "art-b", "art-c", "art-d"), before.coverArtwork())
        assertEquals(before.coverArtwork(), during.coverArtwork())
        assertEquals(before.coverArtwork(), (during.take(2) + before.drop(2)).coverArtwork())
    }

    @Test
    fun `the menu offers what the download bar would`() {
        val once = PlaylistOfflineUi(total = 2, saved = 1, active = 0, failed = 0, canKeepOffline = false, keepsOffline = false)
        assertEquals(PlaylistDownloadChoice.DOWNLOAD, once.menuChoice)
        assertEquals(PlaylistDownloadChoice.STOP, once.copy(active = 1).menuChoice)
        assertEquals(null, once.copy(saved = 2).menuChoice)
        val linked = once.copy(canKeepOffline = true)
        assertEquals(PlaylistDownloadChoice.KEEP_OFFLINE, linked.menuChoice)
        assertEquals(PlaylistDownloadChoice.STOP_KEEPING_OFFLINE, linked.copy(keepsOffline = true).menuChoice)
    }

    private fun PlaylistRowPlan.keys() = rows.map { it.key }

    private fun plan(
        members: List<Long>,
        unavailable: Set<Long> = emptySet(),
        rows: List<PlaylistOnlineRow>,
        pending: Map<String, PendingPlaylistTrackItem> = emptyMap(),
        showOnline: Boolean = true,
    ) = planPlaylistRows(members.map(::song), unavailable, rows, pending, showOnline)

    private fun song(id: Long) = Song(
        id = id, title = "T$id", artist = "A", album = "B", durationMs = 1_000, sourceUri = "content://$id",
    )

    private fun online(id: String, songId: Long? = null, linked: Boolean = true) = PlaylistOnlineRow(track(id), songId, linked)

    private fun track(id: String) = RemoteTrack(
        sourceId = id,
        sourceUrl = "https://music.youtube.com/watch?v=$id",
        title = id,
        artist = "A",
        durationMs = 1_000,
        backend = StreamSource.NEWPIPE,
    )

    private fun pending(id: String, state: PendingCrossSyncState) = PendingPlaylistTrackItem(
        PendingPlaylistTrack(playlistId = 7, remoteTrack = track(id), downloadId = "d-$id", position = 0, createdAtSec = 1, state = state),
        if (state == PendingCrossSyncState.FAILED) DownloadState.Failed("network") else DownloadState.Queued,
    )

    @Test
    fun `an opened online playlist keeps its cover when its page loads`() {
        val listed = YouTubeMusicPlaylist(id = "PL1", title = "Mix", trackCount = 2, thumbnailUrl = "grid")
        val page = YouTubeMusicPlaylist(id = "PL1", title = "Mix 2", trackCount = 3, thumbnailUrl = "top song")

        assertEquals(page.copy(thumbnailUrl = "grid"), listed.withDetailsOf(page))
        assertEquals("top song", listed.copy(thumbnailUrl = null).withDetailsOf(page).thumbnailUrl)
    }
}

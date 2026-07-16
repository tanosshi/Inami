package com.tanos.inami.feature.library.playlist

import com.tanos.inami.data.PendingPlaylistTrack
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistPendingTracksTest {

    @Test
    fun `pending rows preserve remote positions among local tracks`() {
        val rows = mergePlaylistDisplayRows(
            tracks = listOf(song(1), song(2)),
            pendingTracks = listOf(pending("a", position = 1), pending("b", position = 3)),
        )

        assertEquals(
            listOf("local_1", "pending_a", "local_2", "pending_b"),
            rows.map { it.key },
        )
    }

    @Test
    fun `local replacement occupies placeholder position without duplicate row`() {
        val rows = mergePlaylistDisplayRows(
            tracks = listOf(song(1), song(9), song(2)),
            pendingTracks = emptyList(),
        )

        assertEquals(listOf("local_1", "local_9", "local_2"), rows.map { it.key })
        assertEquals(3, rows.size)
    }

    private fun pending(id: String, position: Int) = PendingPlaylistTrackItem(
        pending = PendingPlaylistTrack(
            playlistId = 1,
            remoteTrack = RemoteTrack(
                sourceId = id,
                sourceUrl = "https://music.youtube.com/watch?v=$id",
                title = "Remote $id",
                artist = "Artist",
                durationMs = 1_000,
                backend = StreamSource.NEWPIPE,
            ),
            downloadId = "download-$id",
            position = position,
            createdAtSec = 1,
        ),
        downloadState = DownloadState.Queued,
    )

    private fun song(id: Long) = Song(
        id = id,
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        durationMs = 1_000,
        sourceUri = "content://song/$id",
    )
}

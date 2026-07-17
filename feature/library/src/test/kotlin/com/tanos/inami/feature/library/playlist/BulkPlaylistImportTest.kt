package com.tanos.inami.feature.library.playlist

import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.YouTubeMusicPlaylist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BulkPlaylistImportTest {
    @Test
    fun `parser accepts music and regular YouTube playlist URLs`() {
        val requests = parseBulkPlaylistRequests(
            """
            https://music.youtube.com/playlist?list=PL_music
            https://www.youtube.com/watch?v=track&list=PL_regular
            """.trimIndent(),
        )

        assertEquals(listOf("PL_music", "PL_regular"), requests.map { it.playlistId })
        assertTrue(requests.all { it.validationError == null })
    }

    @Test
    fun `parser deduplicates normalized playlist IDs`() {
        val requests = parseBulkPlaylistRequests(
            """
            https://music.youtube.com/playlist?list=VLPL_same
            https://youtube.com/playlist?list=PL_same
            """.trimIndent(),
        )

        assertEquals(1, requests.size)
        assertEquals("PL_same", requests.single().playlistId)
    }

    @Test
    fun `parser retains invalid rows with a reason`() {
        val request = parseBulkPlaylistRequests("https://example.com/playlist?list=PL_bad").single()

        assertNull(request.playlistId)
        assertEquals("Not a YouTube playlist URL", request.validationError)
    }

    @Test
    fun `auto linked wrappers become deduplicated online entries`() {
        val local = Playlist(
            id = 7,
            name = "Public mix",
            createdAtSec = 1,
            customArtworkUri = "https://img.example/cover.jpg",
        )
        val account = YouTubeMusicPlaylist(id = "remote", title = "Account title", trackCount = 12)
        val entries = playlistListEntries(
            playlists = listOf(local, Playlist(id = 8, name = "Local", createdAtSec = 2)),
            links = listOf(CrossSyncPlaylistLink(7, "remote", 1, autoLinked = true)),
            accountPlaylists = listOf(account),
        )

        assertEquals(listOf(8L), entries.local.map(Playlist::id))
        assertEquals(1, entries.online.size)
        assertEquals("Account title", entries.online.single().title)
    }
}

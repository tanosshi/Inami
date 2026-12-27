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
        assertEquals("Not a YouTube playlist, Spotify playlist or Spotify album link", request.validationError)
    }

    @Test
    fun `parser accepts spotify playlist links by id form and locale paths`() {
        val requests = parseBulkPlaylistRequests(
            """
            https://open.spotify.com/playlist/4jPmFX3Cc6pL626TZZGpG2?si=abc
            https://open.spotify.com/intl-de/playlist/37i9dQZF1DX4UtSsGT1Sbe
            spotify:playlist:5ABHYpK8mBPW5VvpT7NHUy
            https://open.spotify.com/user/spotify/playlist/4uLU6hMCjMI75M1A2tKUQC
            """.trimIndent(),
        )

        assertEquals(4, requests.size)
        assertTrue(requests.all { it.source == BulkPlaylistSource.SPOTIFY && it.validationError == null })
        assertEquals("4jPmFX3Cc6pL626TZZGpG2", requests[0].playlistId)
        assertEquals("https://open.spotify.com/playlist/37i9dQZF1DX4UtSsGT1Sbe", requests[1].canonicalUrl)
    }

    @Test
    fun `parser accepts spotify albums and keeps them apart from playlists`() {
        val id = "4aawyAB9vmqN3uQ7FjRGTy"
        val requests = parseBulkPlaylistRequests(
            """
            https://open.spotify.com/intl-de/album/$id?si=abc
            spotify:album:$id
            https://open.spotify.com/playlist/$id
            https://open.spotify.com/track/$id
            """.trimIndent(),
        )

        assertEquals(listOf("album:$id", id, null), requests.map { it.playlistId })
        assertEquals("https://open.spotify.com/album/$id", requests[0].canonicalUrl)
        assertEquals("https://open.spotify.com/album/$id", spotifyPlaylistLink("album:$id").url)
        assertEquals("https://open.spotify.com/playlist/$id", spotifyPlaylistLink(id).url)
    }

    @Test
    fun `parser keeps equal ids from different services apart`() {
        val sharedId = "PLsameaaaaaaaaaaaaaaaa"
        assertEquals(22, sharedId.length)
        val requests = parseBulkPlaylistRequests(
            """
            https://music.youtube.com/playlist?list=$sharedId
            https://open.spotify.com/playlist/$sharedId
            """.trimIndent(),
        )

        assertEquals(2, requests.size)
        assertEquals(
            listOf(BulkPlaylistSource.YOUTUBE, BulkPlaylistSource.SPOTIFY),
            requests.map { it.source },
        )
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

    @Test
    fun `a synced playlist is listed once, as the user's own`() {
        val entries = playlistListEntries(
            playlists = listOf(Playlist(id = 7, name = "Mine", createdAtSec = 1)),
            links = listOf(CrossSyncPlaylistLink(7, "VLremote", 1)),
            accountPlaylists = listOf(YouTubeMusicPlaylist(id = "remote", title = "Mine")),
        )

        assertEquals(listOf(7L), entries.local.map(Playlist::id))
        assertEquals(emptyList<YouTubeMusicPlaylist>(), entries.online)
    }

    @Test
    fun `a local copy hides its online playlist until the copy is gone`() {
        val account = listOf(YouTubeMusicPlaylist(id = "VLremote", title = "Mine"))
        val copy = Playlist(id = 7, name = "Mine", createdAtSec = 1)
        assertEquals(emptyList<YouTubeMusicPlaylist>(), playlistListEntries(listOf(copy), emptyList(), account, mapOf(7L to "remote")).online)
        assertEquals(1, playlistListEntries(emptyList(), emptyList(), account, mapOf(7L to "remote")).online.size)
    }
}

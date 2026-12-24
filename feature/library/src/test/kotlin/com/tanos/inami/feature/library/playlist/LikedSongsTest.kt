package com.tanos.inami.feature.library.playlist

import com.tanos.inami.feature.library.browse.LibrarySortFilterState
import com.tanos.inami.feature.library.browse.LibrarySortField
import com.tanos.inami.data.AccountConnections
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.YouTubeMusicConnection
import com.tanos.inami.model.OnlineService
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.SpotifyIds
import com.tanos.inami.model.YouTubeMusicLibrary
import com.tanos.inami.model.YouTubeMusicPlaylist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LikedSongsTest {
    private val youTube = online(YouTubeMusicPlaylist("LM", "Liked songs", thumbnailUrl = "yt", isLikedSongs = true))
    private val spotifyPlaylist = YouTubeMusicPlaylist(SpotifyIds.LIKED_SONGS, "Liked Songs", thumbnailUrl = "sp", isLikedSongs = true)
    private val spotify = online(spotifyPlaylist)
    private val mix = online(YouTubeMusicPlaylist("PL1", "Mix"))
    private val synced = PlaylistListItem.Local(Playlist(7, "Liked songs", 1))
    private val syncedLink = CrossSyncPlaylistLink(7, "VLLM", 1, fromYouTubeMusic = true)

    @Test
    fun `two accounts share one entry with Spotify's cover`() {
        val items = listOf(youTube, mix, spotify).withOneLikedSongs(emptyList(), listOf(spotifyPlaylist))
        assertEquals(listOf("Liked songs", "Mix"), items.map { it.title })
        val entry = items.first() as LikedSongsItem
        assertEquals("sp", entry.artwork)
        assertEquals("YouTube Music · Spotify", entry.serviceNames)
        assertNull((listOf(youTube, spotify).withOneLikedSongs(emptyList(), emptyList()).single() as LikedSongsItem).artwork)
    }

    @Test
    fun `one account keeps its own entry`() {
        assertEquals(listOf(mix, spotify), listOf(mix, spotify).withOneLikedSongs(emptyList(), listOf(spotifyPlaylist)))
    }

    @Test
    fun `liked songs kept in sync stay in the entry, the user's own playlists don't join`() {
        val own = PlaylistListItem.Local(Playlist(8, "Liked songs", 1))
        val items = listOf(own, synced, spotify)
        assertEquals(listOf(synced, spotify), items.likedSongsSides(listOf(syncedLink)).map { it.item })
        assertEquals(listOf("local_8", "liked_songs"), items.withOneLikedSongs(listOf(syncedLink), emptyList()).map { it.key })
        assertEquals(listOf(spotify), items.likedSongsSides(listOf(syncedLink.copy(fromYouTubeMusic = false))).map { it.item })
    }

    @Test
    fun `liked songs stay on top once they are kept in sync`() {
        val items = combinedPlaylistItems(
            entries = PlaylistListEntries(local = listOf(Playlist(1, "Alpha", 1), synced.playlist), online = listOf(mix.playlist, spotifyPlaylist)),
            links = listOf(syncedLink),
            favoriteLocalIds = emptySet(),
            state = LibrarySortFilterState(field = LibrarySortField.TITLE),
        )
        assertEquals(listOf("local_7", spotify.key), items.take(2).map { it.key })
    }

    @Test
    fun `the page opens on the last account and waits for it to load`() {
        val both = listOf(youTube, spotify).likedSongsSides(emptyList())
        val connected = YouTubeMusicConnection.Connected(YouTubeMusicLibrary())
        assertEquals(OnlineService.SPOTIFY, likedSongsUi(both, OnlineService.SPOTIFY, AccountConnections(connected, connected))?.selected?.service)
        assertEquals(OnlineService.YOUTUBE_MUSIC, likedSongsUi(both, null, AccountConnections(connected, connected))?.selected?.service)

        val onlyYouTube = both.take(1)
        assertNull(likedSongsUi(onlyYouTube, OnlineService.SPOTIFY, AccountConnections(connected, YouTubeMusicConnection.Loading)))
        val gone = likedSongsUi(onlyYouTube, OnlineService.SPOTIFY, AccountConnections(connected, YouTubeMusicConnection.Disconnected))
        assertEquals(OnlineService.YOUTUBE_MUSIC, gone?.selected?.service)
    }

    private fun online(playlist: YouTubeMusicPlaylist) = PlaylistListItem.Online(playlist, linkedLocalId = null, createdAtSec = null)
}

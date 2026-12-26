package com.tanos.inami.feature.library.playlist

import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.feature.library.browse.LibraryFilterOption
import com.tanos.inami.feature.library.browse.LibrarySortDirection
import com.tanos.inami.feature.library.browse.LibrarySortField
import com.tanos.inami.feature.library.browse.LibrarySortFilterState
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.PlaylistShelf
import com.tanos.inami.model.YouTubeMusicPlaylist
import org.junit.Assert.assertEquals
import org.junit.Test

class CombinedPlaylistSortFilterTest {
    @Test
    fun `last played finds a synced playlist by its online name and keeps unplayed ones last both ways`() {
        fun titles(direction: LibrarySortDirection) = combinedPlaylistItems(
            entries = PlaylistListEntries(
                local = listOf(playlist(1, "Synced", 10), playlist(2, "Never", 20), playlist(3, "Older", 30)),
                online = listOf(YouTubeMusicPlaylist("VLonline", "Online")),
            ),
            links = links,
            favoriteLocalIds = emptySet(),
            state = LibrarySortFilterState(field = LibrarySortField.LAST_PLAYED, direction = direction),
            pins = PlaylistPins(PlaylistShelf(lastPlayedSec = mapOf("linked" to 90L, "3" to 50L, "online" to 70L)), links),
        ).map(PlaylistListItem::title)

        assertEquals(listOf("Synced", "Online", "Older", "Never"), titles(LibrarySortDirection.DESCENDING))
        assertEquals(listOf("Older", "Online", "Synced", "Never"), titles(LibrarySortDirection.ASCENDING))
    }

    @Test
    fun `pins stay on top in the order they were made`() {
        val result = combinedPlaylistItems(
            entries = PlaylistListEntries(
                local = listOf(playlist(1, "Alpha", 10), playlist(2, "Bravo", 20), playlist(3, "Zulu", 30)),
                online = emptyList(),
            ),
            links = emptyList(),
            favoriteLocalIds = emptySet(),
            state = LibrarySortFilterState(field = LibrarySortField.TITLE, pinAutoPlaylists = true),
            autoPlaylistIds = setOf(1),
            pins = PlaylistPins(PlaylistShelf(pins = listOf("3", "2"))),
        )

        assertEquals(listOf("Zulu", "Bravo", "Alpha"), result.map(PlaylistListItem::title))
    }

    private val links = listOf(CrossSyncPlaylistLink(localPlaylistId = 1, remotePlaylistId = "VLlinked", createdAtSec = 1))

    @Test
    fun `title sort combines local and online playlists`() {
        val result = combinedPlaylistItems(
            entries = PlaylistListEntries(
                local = listOf(playlist(1, "Zulu", 20)),
                online = listOf(YouTubeMusicPlaylist("online", "Alpha")),
            ),
            links = emptyList(),
            favoriteLocalIds = emptySet(),
            state = LibrarySortFilterState(field = LibrarySortField.TITLE),
        )

        assertEquals(listOf("Alpha", "Zulu"), result.map(PlaylistListItem::title))
    }

    @Test
    fun `liked filter includes linked online favorites and excludes unlinked online playlists`() {
        val result = combinedPlaylistItems(
            entries = PlaylistListEntries(
                local = listOf(
                    playlist(1, "Local favorite", 10),
                    playlist(2, "Local regular", 20),
                ),
                online = listOf(
                    YouTubeMusicPlaylist("VLlinked", "Linked favorite"),
                    YouTubeMusicPlaylist("unlinked", "Online regular"),
                ),
            ),
            links = listOf(
                CrossSyncPlaylistLink(
                    localPlaylistId = 1,
                    remotePlaylistId = "linked",
                    createdAtSec = 30,
                ),
            ),
            favoriteLocalIds = setOf(1),
            state = LibrarySortFilterState(
                filters = setOf(LibraryFilterOption.LIKED),
            ),
        )

        assertEquals(
            listOf("Linked favorite", "Local favorite"),
            result.map(PlaylistListItem::title),
        )
    }

    @Test
    fun `date sort orders local and linked online playlists together`() {
        val result = combinedPlaylistItems(
            entries = PlaylistListEntries(
                local = listOf(playlist(1, "Older local", 10)),
                online = listOf(YouTubeMusicPlaylist("linked", "Newer online")),
            ),
            links = listOf(
                CrossSyncPlaylistLink(
                    localPlaylistId = 2,
                    remotePlaylistId = "VLlinked",
                    createdAtSec = 30,
                ),
            ),
            favoriteLocalIds = emptySet(),
            state = LibrarySortFilterState(
                field = LibrarySortField.DATE_ADDED,
                direction = LibrarySortDirection.DESCENDING,
            ),
        )

        assertEquals(
            listOf("Newer online", "Older local"),
            result.map(PlaylistListItem::title),
        )
    }

    @Test
    fun `default sort reorders playlists when online content arrives`() {
        val state = LibrarySortFilterState()
        val local = listOf(playlist(1, "Zulu", 10))

        val initial = combinedPlaylistItems(
            entries = PlaylistListEntries(local = local, online = emptyList()),
            links = emptyList(),
            favoriteLocalIds = emptySet(),
            state = state,
        )
        val refreshed = combinedPlaylistItems(
            entries = PlaylistListEntries(
                local = local,
                online = listOf(YouTubeMusicPlaylist("online", "Alpha")),
            ),
            links = emptyList(),
            favoriteLocalIds = emptySet(),
            state = state,
        )

        assertEquals(listOf("Zulu"), initial.map(PlaylistListItem::title))
        assertEquals(listOf("Alpha", "Zulu"), refreshed.map(PlaylistListItem::title))
    }

    @Test
    fun `liked songs stays first for every sorting method`() {
        val entries = PlaylistListEntries(
            local = listOf(playlist(1, "Zulu", 20)),
            online = listOf(
                YouTubeMusicPlaylist("alpha", "Alpha"),
                YouTubeMusicPlaylist("liked", "Liked songs", isLikedSongs = true),
            ),
        )
        val links = listOf(
            CrossSyncPlaylistLink(localPlaylistId = 2, remotePlaylistId = "alpha", createdAtSec = 30),
            CrossSyncPlaylistLink(localPlaylistId = 3, remotePlaylistId = "liked", createdAtSec = 5),
        )
        fun sorted(
            field: LibrarySortField,
            direction: LibrarySortDirection = LibrarySortDirection.ASCENDING,
        ) = combinedPlaylistItems(
            entries = entries,
            links = links,
            favoriteLocalIds = emptySet(),
            state = LibrarySortFilterState(field = field, direction = direction),
            shuffle = { it },
        ).map(PlaylistListItem::title)

        assertEquals(listOf("Liked songs", "Alpha", "Zulu"), sorted(LibrarySortField.TITLE))
        assertEquals(
            listOf("Liked songs", "Zulu", "Alpha"),
            sorted(LibrarySortField.TITLE, LibrarySortDirection.DESCENDING),
        )
        assertEquals(
            listOf("Liked songs", "Alpha", "Zulu"),
            sorted(LibrarySortField.DATE_ADDED, LibrarySortDirection.DESCENDING),
        )
        assertEquals(listOf("Liked songs", "Zulu", "Alpha"), sorted(LibrarySortField.SHUFFLED))
    }

    @Test
    fun `pinned auto playlists lead in their sorted order`() {
        val entries = PlaylistListEntries(
            local = listOf(playlist(1, "Alpha", 10), playlist(2, "On repeat", 20), playlist(3, "Forgotten favourites", 30)),
            online = emptyList(),
        )
        fun titles(pinned: Boolean) = combinedPlaylistItems(
            entries = entries,
            links = emptyList(),
            favoriteLocalIds = emptySet(),
            state = LibrarySortFilterState(field = LibrarySortField.TITLE, pinAutoPlaylists = pinned),
            autoPlaylistIds = setOf(2L, 3L),
        ).map(PlaylistListItem::title)

        assertEquals(listOf("Forgotten favourites", "On repeat", "Alpha"), titles(pinned = true))
        assertEquals(listOf("Alpha", "Forgotten favourites", "On repeat"), titles(pinned = false))
    }

    @Test
    fun `shuffle receives both playlist sources`() {
        val result = combinedPlaylistItems(
            entries = PlaylistListEntries(
                local = listOf(playlist(1, "Local", 10)),
                online = listOf(YouTubeMusicPlaylist("online", "Online")),
            ),
            links = emptyList(),
            favoriteLocalIds = emptySet(),
            state = LibrarySortFilterState(field = LibrarySortField.SHUFFLED),
            shuffle = { it.asReversed() },
        )

        assertEquals(listOf("Online", "Local"), result.map(PlaylistListItem::title))
    }

    private fun playlist(id: Long, name: String, createdAtSec: Long) = Playlist(
        id = id,
        name = name,
        createdAtSec = createdAtSec,
    )
}

package com.tanos.inami.feature.shell.nav

import com.tanos.inami.feature.shell.settings.songinfo.SongInfoDestination
import com.tanos.inami.model.OnlineService
import com.tanos.inami.provider.ui.HigherQualitySongs
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.model.LibraryTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationLogicTest {

    @Test
    fun `tab mapping and route serialization cover all supported keys`() {
        assertEquals(LibraryTab.entries.size, LibraryTab.entries.map { it.toNavKey() }.distinct().size)
        assertEquals(emptyList<NavKey>(), topNavRoutes(emptyList()))

        val keys = listOf(
            Home,
            Library,
            Tracks,
            Albums,
            Artists,
            Playlists,
            Folders,
            Genres,
            Favourites,
            Settings,
            PlayerLook,
            NotificationStyle,
            ProgressBarStyles,
            Downloads,
            Search,
            Help,
            AlbumDetail("album:/id|with separators"),
            ArtistDetail("artist:/id", "Artist | Name", "https://example.com/a|b.jpg"),
            ArtistOnlineSongs("Online | Artist", "https://example.com/online.jpg"),
            ArtistLocalSongs(11, "Local | Artist"),
            PlaylistDetail(42),
            PlaylistCrossSync(42),
            BulkPlaylistImport,
            AccountLogin(OnlineService.SPOTIFY),
            LikedSongs,
            OnlinePlaylistDetail("list|id", "Long | playlist", "https://example.com/art.jpg", 18),
            GenreDetail(7, "Alt | Rock"),
            TagEditor(7),
            MetadataInspector,
            SongInfoPage(SongInfoDestination.ARTIST_PHOTOS),
            SongInfoPage(SongInfoDestination.FILES),
            RecyclingBin,
            CrossSyncing,
            SmartPlaylistEditor(null),
            SmartPlaylistEditor(9),
            SongProperties(5),
            LyricsEditor(5),
            OnlineSongProperties(
                title = "Online | title",
                artist = "Artist/name",
                artworkUrl = "https://example.com/a|b.jpg",
                sourceUrl = "https://example.com/watch?v=1|2",
                durationMs = 241_000,
            ),
            MostPlayed,
            RecentlyPlayed,
            FolderPicker,
            Lyrics,
            Streaming,
            Comments(null),
            Comments(8),
            HigherQualitySongs,
            ResolveProgress,
            TranslationProgress,
            SettingsCategoryDetail(SettingsCategory.AMBIENCE),
            SettingsCategoryDetail(SettingsCategory.LYRICS, "lyrics|index"),
        )
        keys.forEach { key -> assertEquals("key=$key", key, resolveKey(keyId(key))) }
        assertEquals(
            SettingsCategoryDetail(SettingsCategory.PERSONALIZATION, "THEME_MODE"),
            resolveKey("settingsCategory:THEME|THEME_MODE"),
        )
        listOf("enrichmentProgress", "metadataEnricherSettings").forEach { old ->
            assertEquals(old, SettingsCategoryDetail(SettingsCategory.METADATA), resolveKey(old))
        }
        assertNull(resolveKey("songInfo:NOT_A_PAGE"))
        assertNull(resolveKey("playlist:not-a-number"))
        assertNull(resolveKey("unknown"))
    }

    @Test
    fun `multi back stack preserves tabs handles back and removes details`() {
        val stack = TopLevelBackStack(Home)
        stack.add(AlbumDetail("a"))
        stack.switchTo(Tracks)
        stack.add(TagEditor(1))
        stack.switchTo(Home)

        assertEquals(2, stack.currentTabDepth)
        assertTrue(stack.contains(TagEditor(1)))
        stack.remove(TagEditor(1))
        assertFalse(stack.contains(TagEditor(1)))
        stack.removeLast()
        assertEquals(1, stack.currentTabDepth)
        stack.removeLast()
        assertEquals(Tracks, stack.topLevelRoute)
    }

    @Test
    fun `repeated navigation to the visible destination is single top`() {
        val stack = TopLevelBackStack(Home)
        val detail = AlbumDetail("same")

        stack.add(detail)
        stack.add(detail)

        assertEquals(listOf(Home, detail), stack.entries)
        assertEquals(2, stack.currentTabDepth)
    }

    @Test
    fun `bulk playlist import stays on the playlist stack after restoration`() {
        val original = TopLevelBackStack(Playlists).apply { add(BulkPlaylistImport) }
        val saver = TopLevelBackStack.saver(Playlists, ::resolveKey)
        val saved = with(saver) { androidx.compose.runtime.saveable.SaverScope { true }.save(original) }
        val restored = saver.restore(saved!!)

        assertEquals(BulkPlaylistImport, restored!!.currentTop)
        assertEquals(listOf(Playlists, BulkPlaylistImport), restored.entries)
    }

    @Test
    fun `saver restores current route order and nested stacks`() {
        val original = TopLevelBackStack(Home).apply {
            add(AlbumDetail("x"))
            switchTo(Playlists)
            add(PlaylistDetail(5))
        }
        val saver = TopLevelBackStack.saver(Home, ::resolveKey)
        val saved = with(saver) { androidx.compose.runtime.saveable.SaverScope { true }.save(original) }
        val restored = saver.restore(saved!!)

        assertEquals(original.topLevelRoute, restored!!.topLevelRoute)
        assertEquals(original.snapshotOrder(), restored.snapshotOrder())
        assertEquals(original.snapshotStacks(), restored.snapshotStacks())
    }

    @Test
    fun `hidden favourites is transient while selected`() {
        val configuredRoutes = listOf(Home, Tracks)

        assertEquals(
            listOf(Home, Tracks, Favourites),
            topNavRoutesWithTransientSelection(configuredRoutes, Favourites),
        )
        assertEquals(
            configuredRoutes,
            topNavRoutesWithTransientSelection(configuredRoutes, Tracks),
        )
        assertEquals(
            configuredRoutes + Favourites,
            topNavRoutesWithTransientSelection(configuredRoutes + Favourites, Favourites),
        )
    }

    @Test
    fun `detail entries hold only pushed screens of the active tab`() {
        val stack = TopLevelBackStack(Home)
        assertTrue(stack.detailEntries.isEmpty())

        stack.add(RecentlyPlayed)
        stack.add(AlbumDetail("x"))
        assertEquals(listOf(RecentlyPlayed, AlbumDetail("x")), stack.detailEntries)

        stack.add(TagEditor(1))
        stack.switchTo(Tracks)
        assertTrue(stack.detailEntries.isEmpty())
        stack.add(TagEditor(2))
        assertEquals(listOf(TagEditor(2)), stack.detailEntries)
    }

    @Test
    fun `home shortcuts push onto the home stack without switching tabs`() {
        listOf(RecentlyPlayed, MostPlayed, RecentlyAdded, FavouritesDetail, GenresDetail).forEach { destination ->
            val stack = TopLevelBackStack(Home)
            stack.openHomeDestination(destination)
            assertEquals(Home, stack.topLevelRoute)
            assertEquals(destination, stack.currentTop)
            assertEquals(2, stack.currentTabDepth)
            assertEquals(destination, resolveKey(keyId(destination)))
        }
    }

    @Test
    fun `removeFromCurrentTab pops the closing screen even when another was pushed above it`() {
        val stack = TopLevelBackStack(Home)
        stack.add(RecentlyPlayed)
        stack.add(AlbumDetail("x"))

        stack.removeFromCurrentTab(RecentlyPlayed)

        assertEquals(listOf(Home, AlbumDetail("x")), stack.snapshotStacks()[Home])
        stack.removeFromCurrentTab(Home)
        assertEquals(2, stack.currentTabDepth)
    }
}

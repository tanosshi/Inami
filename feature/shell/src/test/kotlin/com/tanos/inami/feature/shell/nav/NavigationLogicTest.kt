package com.tanos.inami.feature.shell.nav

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
        assertEquals(TOP_NAV_ROUTES, topNavRoutes(emptyList()))

        val keys = listOf(
            Home, Tracks, Albums, Artists, Playlists, BulkPlaylistImport, Folders, Genres, Favourites,
            Profile, Settings, Search, Help, AlbumDetail("album:id"), ArtistDetail("artist:id"),
            PlaylistDetail(42), TagEditor(7), SmartPlaylistEditor(null), SmartPlaylistEditor(9),
            MostPlayed, FolderPicker, MetadataInspector, MetadataEnricherSettings,
        )
        keys.forEach { key -> assertEquals("key=$key", key, resolveKey(keyId(key))) }
        assertNull(resolveKey("playlist:not-a-number"))
        assertNull(resolveKey("unknown"))
    }

    @Test
    fun `profile full route codec round trips`() {
        assertEquals("profileFull", keyId(ProfileFull))
        assertEquals(ProfileFull, resolveKey(keyId(ProfileFull)))
    }

    @Test
    fun `profile full survives saver restoration`() {
        val original = TopLevelBackStack(Home).apply { add(ProfileFull) }
        val saver = TopLevelBackStack.saver(Home, ::resolveKey)
        val saved = with(saver) { androidx.compose.runtime.saveable.SaverScope { true }.save(original) }
        val restored = saver.restore(saved!!)

        assertEquals(ProfileFull, restored!!.currentTop)
        assertEquals(original.snapshotStacks(), restored.snapshotStacks())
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
}

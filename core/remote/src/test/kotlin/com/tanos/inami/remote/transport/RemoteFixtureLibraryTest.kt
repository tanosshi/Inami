package com.tanos.inami.remote.transport

import com.tanos.inami.remote.protocol.RemoteLyricsKind
import com.tanos.inami.remote.transport.RemoteFixtureLibrary.Companion.songId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteFixtureLibraryTest {
    @Test
    fun sameSeedProducesIdenticalLibraries() {
        val first = RemoteFixtureLibrary.generate(seed = 7, songCount = 1_000)
        val second = RemoteFixtureLibrary.generate(seed = 7, songCount = 1_000)
        assertEquals(first.songs, second.songs)
        assertEquals(first.playlists, second.playlists)
        assertEquals(first.playlistItems, second.playlistItems)

        val other = RemoteFixtureLibrary.generate(seed = 8, songCount = 1_000)
        assertNotEquals(first.songs.map { it.durationMs }, other.songs.map { it.durationMs })
    }

    @Test
    fun includesFocusSection85EdgeCases() {
        val library = RemoteFixtureLibrary.generate(songCount = 1_000)
        val songs = library.songs

        assertEquals(RemoteFixtureLibrary.LONG_TITLE_LENGTH, songs[0].title!!.length)
        assertEquals("夜に駆ける", songs[1].title)
        assertTrue(songs[2].title!!.contains("🌈"))
        assertEquals(3, songs[0].artists.size)
        assertNull(songs[0].artwork)
        assertNull(songs[13].artwork)
        assertFalse(songs[5].available)
        assertEquals(RemoteFixtureLibrary.HIGH_PLAY_COUNT, songs[3].playCount)
        assertEquals("宇多田ヒカル", library.artists[0].name)
        assertEquals("初恋", library.albums[0].title)

        assertTrue(library.playlistItems.getValue(RemoteFixtureLibrary.EMPTY_PLAYLIST_ID).isEmpty())
        assertEquals(1_000, library.playlistItems.getValue(RemoteFixtureLibrary.HUGE_PLAYLIST_ID).size)
        val duplicates = library.playlistItems.getValue(RemoteFixtureLibrary.DUPLICATE_PLAYLIST_ID)
        assertEquals(listOf(songId(0), songId(1), songId(0)), duplicates.map { it.songId })
        assertEquals(3, duplicates.map { it.itemId }.toSet().size)

        assertEquals(RemoteLyricsKind.PLAIN, library.lyrics.getValue(songId(0)).kind)
        assertEquals(RemoteLyricsKind.SYNCED, library.lyrics.getValue(songId(1)).kind)
        assertEquals(RemoteLyricsKind.NONE, library.lyrics.getValue(songId(2)).kind)
    }

    @Test
    fun generatesLargeLibrariesWithStableUniqueIds() {
        for (count in listOf(1_000, 10_000, 50_000)) {
            val songs = RemoteFixtureLibrary.generate(seed = 3, songCount = count).songs
            assertEquals(count, songs.size)
            assertEquals(count, songs.map { it.id }.toSet().size)
            assertEquals(songId(count - 1), songs.last().id)
            assertEquals(songs.map { it.id }.sorted(), songs.map { it.id })
        }
    }
}

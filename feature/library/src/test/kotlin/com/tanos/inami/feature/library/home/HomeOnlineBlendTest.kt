package com.tanos.inami.feature.library.home

import com.tanos.inami.model.HomeDataSource
import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.tanos.inami.model.isOnlineSongId
import com.tanos.inami.model.onlineTrackKey

class HomeOnlineBlendTest {
    private fun song(id: Long) = Song(id = id, title = "Song $id", artist = "Artist $id", album = "Album", durationMs = 0, sourceUri = "")

    private fun online(title: String, weight: Float) = OnlineHomeTrack(
        key = onlineTrackKey(title, "Online"),
        title = title,
        artist = "Online",
        weight = weight,
        origins = setOf(HomeDataSource.YOUTUBE_MUSIC),
    )

    @Test
    fun everyThirdSlotIsOnlineEvenWithAWellPlayedLibrary() {
        val library = (1L..20L).map(::song)
        val blended = blendOnlineIntoSongs(library, listOf(online("A", 0.2f), online("B", 0.9f)), limit = 9)

        assertEquals(9, blended.size)
        assertTrue(isOnlineSongId(blended[2].id))
        assertTrue(isOnlineSongId(blended[5].id))
        assertEquals("B", blended[2].title)
        assertEquals(listOf(1L, 2L, 3L, 4L), blended.filterNot { isOnlineSongId(it.id) }.take(4).map(Song::id))
    }

    @Test
    fun onlineCopiesOfLibrarySongsAreSkipped() {
        val library = listOf(song(1))
        val duplicate = online("Song 1", 1f).copy(key = onlineTrackKey("Song 1", "Artist 1"))
        assertEquals(listOf(1L), blendOnlineIntoSongs(library, listOf(duplicate), limit = 5).map(Song::id))
    }
}

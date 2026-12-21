package com.tanos.inami.data.impl

import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OwnedSongMatcherTest {
    @Test
    fun `same title and artist is the same song`() {
        assertEquals(1L, OwnedSongMatcher(listOf(song(1, "Blue Hour"))).find(track("Blue Hour"))?.id)
    }

    @Test
    fun `live versions, other artists and other lengths are not`() {
        assertNull(OwnedSongMatcher(listOf(song(1, "Blue Hour (Live)"))).find(track("Blue Hour")))
        assertNull(OwnedSongMatcher(listOf(song(1, "Blue Hour", artist = "Somebody"))).find(track("Blue Hour")))
        assertNull(OwnedSongMatcher(listOf(song(1, "Blue Hour", durationMs = 400_000))).find(track("Blue Hour")))
    }

    @Test
    fun `a video id in the file name wins over its tags`() {
        val library = listOf(song(1, "Whatever", displayName = "Whatever [abcdefghijk].mp3"), song(2, "Blue Hour"))
        assertEquals(1L, OwnedSongMatcher(library).find(track("Blue Hour"))?.id)
    }

    @Test
    fun `files that are gone do not count`() {
        assertNull(OwnedSongMatcher(listOf(song(1, "Blue Hour").copy(isUnavailable = true))).find(track("Blue Hour")))
    }

    private fun song(
        id: Long,
        title: String,
        artist: String = "Artist",
        durationMs: Long = 200_000,
        displayName: String = "$title.mp3",
    ) = SongEntity(
        id = id,
        mediaUri = "content://$id",
        displayName = displayName,
        title = title,
        artist = artist,
        album = "Album",
        durationMs = durationMs,
    )

    private fun track(title: String) = RemoteTrack(
        sourceId = "abcdefghijk",
        sourceUrl = "https://music.youtube.com/watch?v=abcdefghijk",
        title = title,
        artist = "Artist",
        durationMs = 200_000,
        backend = StreamSource.NEWPIPE,
    )
}

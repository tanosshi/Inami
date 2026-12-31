package com.tanos.inami.data.external

import android.provider.MediaStore
import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExternalPlayIntentsTest {

    @Test
    fun `watch, music, short and youtu_be links give the video id`() {
        assertEquals("dQw4w9WgXcQ", ExternalPlayIntents.youtubeVideoId("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RDAMVM"))
        assertEquals("dQw4w9WgXcQ", ExternalPlayIntents.youtubeVideoId("https://www.youtube.com/watch?feature=share&v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", ExternalPlayIntents.youtubeVideoId("https://youtu.be/dQw4w9WgXcQ?si=abc"))
        assertEquals("dQw4w9WgXcQ", ExternalPlayIntents.youtubeVideoId("https://m.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", ExternalPlayIntents.youtubeVideoId("https://www.youtube.com/live/dQw4w9WgXcQ?feature=share"))
        assertEquals("dQw4w9WgXcQ", ExternalPlayIntents.youtubeVideoId("https://www.youtube.com/embed/dQw4w9WgXcQ"))
    }

    @Test
    fun `playlists, channels, other hosts and malformed ids are not songs`() {
        assertNull(ExternalPlayIntents.youtubeVideoId("https://music.youtube.com/playlist?list=PL123"))
        assertNull(ExternalPlayIntents.youtubeVideoId("https://www.youtube.com/@channel"))
        assertNull(ExternalPlayIntents.youtubeVideoId("https://example.com/watch?v=dQw4w9WgXcQ"))
        assertNull(ExternalPlayIntents.youtubeVideoId("https://youtu.be/short"))
        assertNull(ExternalPlayIntents.youtubeVideoId("not a link"))
    }

    private fun song(id: Long, title: String, artist: String, album: String = "", track: Int = 0) =
        Song(id = id, title = title, artist = artist, album = album, durationMs = 0, trackNumber = track, sourceUri = "content://$id")

    @Test
    fun `a song request puts the exact title first`() {
        val ranked = rankExternalSearch(
            listOf(song(1, "Kerala Dub", "Bonobo"), song(2, "Kerala", "Bonobo"), song(3, "Keralan", "Other")),
            ExternalPlayRequest.Search(query = "kerala"),
        )
        assertEquals(listOf(2L, 1L, 3L), ranked.map(Song::id))
    }

    @Test
    fun `an artist request keeps only that artist in album order`() {
        val ranked = rankExternalSearch(
            listOf(song(1, "B", "Bonobo", "Migration", 2), song(2, "A", "Bonobo", "Migration", 1), song(3, "Bonobo", "Someone")),
            ExternalPlayRequest.Search(query = "bonobo", focus = MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE, artist = "Bonobo"),
        )
        assertEquals(listOf(2L, 1L), ranked.map(Song::id))
    }
}

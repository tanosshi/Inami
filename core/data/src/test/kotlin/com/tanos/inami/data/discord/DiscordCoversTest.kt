package com.tanos.inami.data.discord

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscordCoversTest {

    private val song = Song(
        id = 1, title = "Revolution.", artist = "MONGOPSY", album = "Unknown album", durationMs = 121_400L, sourceUri = "content://1",
    )
    private val still = "https://i.ytimg.com/vi/2cewNVmJW3k/mqdefault.jpg"

    private fun track(song: Song) = DiscordTrack.of(song, song.durationMs, playing = true, positionMs = 0L, nowMs = 0L)

    private fun upload(id: String, title: String, artist: String, seconds: Long) = RemoteTrack(
        sourceId = id, sourceUrl = "https://www.youtube.com/watch?v=$id", title = title, artist = artist,
        durationMs = seconds * 1_000L, backend = StreamSource.NEWPIPE,
    )

    @Test
    fun `a song only on YouTube gets the picture of its upload`() {
        val uploads = listOf(
            upload("AAAAAAAAAAA", "Revolution", "Bad Mongos", 121),
            upload("BBBBBBBBBBB", "REVOLUTION. (Slowed)", "MONGOPSY", 121),
            upload("CCCCCCCCCCC", "REVOLUTION.", "MONGOPSY", 300),
            upload("M5w0yXVXseg", "ATONEMENT", "MONGOPSY", 121),
            upload("2cewNVmJW3k", "REVOLUTION.", "MONGOPSY", 121),
        )
        assertEquals(still, DiscordCoverLinks.matchingStill(track(song), uploads))
        assertNull(DiscordCoverLinks.matchingStill(track(song), uploads.dropLast(1)))
    }

    @Test
    fun `a stream brings its own picture`() {
        assertEquals(still, track(song.copy(streamSourceUrl = "https://music.youtube.com/watch?v=2cewNVmJW3k")).uploadStill)
        assertEquals(still, track(song.copy(artworkUri = "https://i.ytimg.com/vi/2cewNVmJW3k/hqdefault.jpg?sqp=x")).uploadStill)
        val cover = "https://a1.mzstatic.com/image/thumb/a.jpg/600x600bb.jpg"
        assertEquals(cover, track(song.copy(artworkUri = cover)).webCover)
    }

    @Test
    fun `pictures from private servers and the phone stay private`() {
        listOf(
            "https://music.home.example/rest/getCoverArt?u=me&t=secret",
            "http://a1.mzstatic.com/a.jpg",
            "https://mzstatic.com.evil.example/a.jpg",
            "content://media/1",
            null,
        ).forEach { assertNull(it, track(song.copy(artworkUri = it)).webCover) }
    }

    @Test
    fun `an unknown album is neither searched nor shown`() {
        assertEquals("", track(song).album)
        assertEquals("Revolution.", DiscordCard.of(track(song), "mp:x").largeText)
    }
}

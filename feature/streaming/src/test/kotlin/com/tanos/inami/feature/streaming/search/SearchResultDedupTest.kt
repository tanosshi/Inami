package com.tanos.inami.feature.streaming.search

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchResultDedupTest {

    @Test
    fun `drops remote track that duplicates a local song`() {
        val local = song(title = "Bohemian Rhapsody", artist = "Queen")
        val tracks = listOf(
            remoteTrack(title = "Bohemian Rhapsody", artist = "Queen"),
            remoteTrack(title = "Under Pressure", artist = "Queen"),
        )

        val result = dedupeRemoteTracks(tracks, listOf(local))

        assertEquals(listOf("Under Pressure"), result.map { it.title })
    }

    @Test
    fun `matching ignores case and surrounding whitespace`() {
        val local = song(title = "Bohemian Rhapsody", artist = "Queen")
        val tracks = listOf(remoteTrack(title = "  bohemian   rhapsody ", artist = "QUEEN"))

        assertTrue(dedupeRemoteTracks(tracks, listOf(local)).isEmpty())
    }

    @Test
    fun `remote track with no artist matches on title alone`() {
        val local = song(title = "Clocks", artist = "Coldplay")
        val tracks = listOf(remoteTrack(title = "Clocks", artist = null))

        assertTrue(dedupeRemoteTracks(tracks, listOf(local)).isEmpty())
    }

    @Test
    fun `different artist keeps the remote track`() {
        val local = song(title = "Hello", artist = "Adele")
        val tracks = listOf(remoteTrack(title = "Hello", artist = "Lionel Richie"))

        assertEquals(1, dedupeRemoteTracks(tracks, listOf(local)).size)
    }

    @Test
    fun `keeps all tracks when there are no local results`() {
        val tracks = listOf(
            remoteTrack(title = "Hello", artist = "Adele"),
            remoteTrack(title = "Clocks", artist = "Coldplay"),
        )

        assertEquals(2, dedupeRemoteTracks(tracks, emptyList()).size)
    }

    @Test
    fun `large local result set preserves artist-aware matching`() {
        val local = (1..250).map { index ->
            song(title = "Track $index", artist = "Artist $index")
        }
        val tracks = listOf(
            remoteTrack(title = "Track 250", artist = "Artist 250"),
            remoteTrack(title = "Track 250", artist = "Different Artist"),
            remoteTrack(title = "New Track", artist = "New Artist"),
        )

        val result = dedupeRemoteTracks(tracks, local)

        assertEquals(listOf("Different Artist", "New Artist"), result.map { it.artist })
    }

    private fun song(title: String, artist: String) = Song(
        id = 1,
        title = title,
        artist = artist,
        album = "Album",
        durationMs = 200_000,
        sourceUri = "file:///music/song.mp3",
    )

    private fun remoteTrack(title: String, artist: String?) = RemoteTrack(
        sourceId = "sid:$title",
        sourceUrl = "https://example.com/$title",
        title = title,
        artist = artist,
        backend = StreamSource.YT_DLP,
    )
}

package com.tanos.inami.feature.shell

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistDetailRemoteDedupTest {

    @Test
    fun `dedupe artist tracks ignores case spacing and punctuation`() {
        val tracks = listOf(
            track(id = "newpipe-1", title = "Hello", artist = "Adele"),
            track(id = "newpipe-2", title = " hello ", artist = "ADELE"),
            track(id = "newpipe-3", title = "Hello!", artist = "Adele"),
        )

        assertEquals(listOf("newpipe-1"), tracks.dedupeArtistTracks().map { it.sourceId })
    }

    @Test
    fun `dedupe artist tracks keeps same title from different artists`() {
        val tracks = listOf(
            track(id = "one", title = "Hello", artist = "Adele"),
            track(id = "two", title = "Hello", artist = "Lionel Richie"),
        )

        assertEquals(listOf("one", "two"), tracks.dedupeArtistTracks().map { it.sourceId })
    }

    @Test
    fun `dedupe artist tracks keeps one row per upload even when metadata differs`() {
        val tracks = listOf(
            track(id = "the-cure-boys-dont-cry", title = "Boys Don't Cry", artist = "The Cure"),
            track(id = "the-cure-boys-dont-cry", title = "Boys Dont Cry (Remastered)", artist = "Cure"),
        )

        assertEquals(1, tracks.dedupeArtistTracks().size)
    }

    @Test
    fun `dedupe artist tracks folds video copies but keeps live takes`() {
        val tracks = listOf(
            track(id = "video", title = "Hello (Official Video)", artist = "Adele"),
            track(id = "topic", title = "Hello", artist = "Adele"),
            track(id = "live", title = "Hello (Live)", artist = "Adele"),
        )

        assertEquals(listOf("video", "live"), tracks.dedupeArtistTracks().map { it.sourceId })
    }

    @Test
    fun `artist songs page into groups of five`() {
        val songs = (1L..12L).map { song(it) }

        val pages = songs.artistSongPages(emptySet())

        assertEquals(listOf(5, 5, 2), pages.map { it.size })
    }

    @Test
    fun `artist song ranking puts favourites before track order`() {
        val songs = listOf(
            song(id = 1, trackNumber = 1, title = "A"),
            song(id = 2, trackNumber = 2, title = "B"),
            song(id = 3, trackNumber = 3, title = "C"),
        )

        assertEquals(listOf(3L, 1L, 2L), songs.rankedArtistSongs(setOf(3)).map { it.id })
    }

    private fun track(id: String, title: String, artist: String?) = RemoteTrack(
        sourceId = id,
        sourceUrl = "https://example.com/$id",
        title = title,
        artist = artist,
        backend = StreamSource.NEWPIPE,
    )

    private fun song(
        id: Long,
        trackNumber: Int = id.toInt(),
        title: String = "Song $id",
    ) = Song(
        id = id,
        title = title,
        artist = "Artist",
        album = "Album",
        durationMs = 180_000L,
        trackNumber = trackNumber,
        sourceUri = "content://song/$id",
    )
}

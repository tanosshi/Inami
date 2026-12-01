package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SpotifyImportTrack
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyTrackMatchingTest {
    @Test
    fun `same title alone is rejected`() {
        val track = track("Song", "Artist", 0)

        assertEquals(0, spotifyMatchScore(candidate("Song", "Karaoke Hits", 0), track))
    }

    @Test
    fun `artist match survives a leading article`() {
        val title = "There Is a Light That Never Goes Out - 2011 Remaster"
        val score = spotifyMatchScore(
            candidate(title, "The Smiths", 244_500),
            track(title, "The Smiths", 244_000),
        )

        assertTrue(score >= SPOTIFY_MATCH_THRESHOLD)
    }

    @Test
    fun `close duration carries an unknown artist`() {
        val score = spotifyMatchScore(candidate("Song", null, 181_000), track("Song", "Artist", 180_000))

        assertTrue(score >= SPOTIFY_MATCH_THRESHOLD)
    }

    @Test
    fun `short artist names still match exactly`() {
        val score = spotifyMatchScore(candidate("Song", "AC/DC", 0), track("Song", "AC/DC", 0))

        assertTrue(score >= SPOTIFY_MATCH_THRESHOLD)
    }

    @Test
    fun `a longer unrelated title is rejected`() {
        val score = spotifyMatchScore(candidate("Another Song", "Artist", 180_000), track("Song", "Artist", 180_000))

        assertEquals(0, score)
    }

    @Test
    fun `remaster suffix does not hide the song`() {
        val score = spotifyMatchScore(
            candidate("Dreams", "Fleetwood Mac", 257_000),
            track("Dreams - 2004 Remaster", "Fleetwood Mac", 257_800),
        )

        assertTrue(score >= SPOTIFY_MATCH_THRESHOLD)
    }

    @Test
    fun `artist prefixes far apart are rejected`() {
        val score = spotifyMatchScore(candidate("Song", "Radio", 0), track("Song", "Radiohead", 0))

        assertEquals(0, score)
    }

    @Test
    fun `artist tokens do not match inside longer words`() {
        val score = spotifyMatchScore(candidate("Song", "Aphex Twin", 0), track("Song", "A\$AP Rocky", 0))

        assertEquals(0, score)
    }

    @Test
    fun `bracketed edition text is ignored`() {
        val score = spotifyMatchScore(
            candidate("Song (Official Video)", "Artist", 180_000),
            track("Song", "Artist", 180_000),
        )

        assertTrue(score >= SPOTIFY_MATCH_THRESHOLD)
    }

    private fun track(title: String, artist: String, durationMs: Long) =
        SpotifyImportTrack(uri = "spotify:track:abc", title = title, artist = artist, durationMs = durationMs)

    private fun candidate(title: String, artist: String?, durationMs: Long) = RemoteTrack(
        sourceId = "video",
        sourceUrl = "https://music.youtube.com/watch?v=video",
        title = title,
        artist = artist,
        durationMs = durationMs,
        backend = StreamSource.NEWPIPE,
    )
}

package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class MinimalQuickFilterTest {

    @Test
    fun `release suffix filtering is case insensitive and reversible`() {
        val song = Song(
            id = 1,
            title = "Bloom - Single",
            artist = "Ichiko Aoba",
            album = "Bloom - EP",
            durationMs = 1,
            sourceUri = "file:///bloom",
        )

        assertEquals("Bloom", song.applyMinimalQuickFilter(true)?.title)
        assertEquals("Bloom", song.applyMinimalQuickFilter(true)?.album)
        assertEquals("Bloom - Single", song.applyMinimalQuickFilter(false)?.title)
    }

    @Test
    fun `unknown artist entries are hidden only while enabled`() {
        val artist = Artist(id = 4, name = "<UNKNOWN>")

        assertNull(artist.applyMinimalQuickFilter(true))
        assertEquals(artist, artist.applyMinimalQuickFilter(false))
    }

    @Test
    fun `remote search metadata uses the same filter`() {
        val track = RemoteTrack(
            sourceId = "remote-1",
            sourceUrl = "https://example.test/track",
            title = "Bloom - Single",
            artist = "Ichiko Aoba",
            album = "Bloom - EP",
            backend = StreamSource.YT_DLP,
        )

        val filtered = track.applyMinimalQuickFilter(true)
        assertEquals("Bloom", filtered?.title)
        assertEquals("Bloom", filtered?.album)
        assertEquals(track, track.applyMinimalQuickFilter(false))
        assertNull(RemoteArtist("artist-1", "<unknown>").applyMinimalQuickFilter(true))
    }

    @Test
    fun `radio metadata removes matching artist prefix with optional article`() {
        val candidate = RecommendationCandidate(
            remoteId = "remote-1",
            title = "Rory in early 20s - Yaderi",
            artists = listOf("Rory in the early 20s"),
            source = RecommendationSource.YOUTUBE_MUSIC,
            providerRank = 0,
        )

        assertEquals("Yaderi", candidate.applyMinimalQuickFilter(true)?.title)
        assertEquals(candidate, candidate.applyMinimalQuickFilter(false))
    }

    @Test
    fun `non release hyphenated names remain unchanged`() {
        assertEquals("A-B", "A-B".withoutReleaseSuffix())
        assertEquals("Live - Berlin", "Live - Berlin".withoutReleaseSuffix())
        val track = RemoteTrack(
            sourceId = "remote-2",
            sourceUrl = "https://example.test/track",
            title = "Live - Berlin",
            artist = "Other Artist",
            backend = StreamSource.NEWPIPE,
        )
        assertEquals("Live - Berlin", track.applyMinimalQuickFilter(true)?.title)
    }

    @Test
    fun `upload labels leave online titles`() {
        fun cleaned(title: String) = RemoteTrack(
            sourceId = "id",
            sourceUrl = "https://www.youtube.com/watch?v=id",
            title = title,
            artist = "ILLIT",
            backend = StreamSource.NEWPIPE,
        ).applyMinimalQuickFilter(enabled = true)?.title

        assertEquals("Sunday Morning", cleaned("Sunday Morning (Official Video)"))
        assertEquals("Sunday Morning", cleaned("Sunday Morning [Official Lyric Video]"))
        assertEquals("Sunday Morning", cleaned("Sunday Morning (Audio)"))
        assertEquals("Sunday Morning", cleaned("Sunday Morning (Music Video)"))
        assertEquals("Sunday Morning", cleaned("ILLIT - Sunday Morning | Official MV"))
        assertEquals("Sunday Morning (Live)", cleaned("Sunday Morning (Live)"))
        assertEquals("Sunday Morning (Remix)", cleaned("Sunday Morning (Remix) (Official Audio)"))
    }

    @Test
    fun `a title that is only a label is kept`() {
        assertEquals("Official Video", "Official Video".withoutUploadLabels())
    }

    @Test
    fun `every stored form of a missing artist counts as unknown`() {
        listOf("<unknown>", " Unknown Artist ", "UNKNOWN ARTIST").forEach { assertTrue(it, it.isUnknownArtistName()) }
        listOf("Unknown Mortal Orchestra", "The Unknown Artists", "").forEach { assertFalse(it, it.isUnknownArtistName()) }
        assertEquals("LOWER(TRIM(songs.artist)) NOT IN ('<unknown>', 'unknown artist')", excludeUnknownArtistSql("songs.artist"))
    }
}

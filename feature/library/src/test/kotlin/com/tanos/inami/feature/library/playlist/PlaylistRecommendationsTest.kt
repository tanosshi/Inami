package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RecommendationSource
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import com.tanos.inami.model.mergeRecommendationCandidates
import com.tanos.inami.model.playlistRecommendationSeeds
import com.tanos.inami.model.recommendationIdentityKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistRecommendationsTest {

    private fun song(id: Long, title: String, artist: String, addedSec: Long = id) = Song(
        id = id,
        title = title,
        artist = artist,
        album = "Album",
        durationMs = 180_000L,
        sourceUri = "content://song/$id",
        dateAddedSec = addedSec,
    )

    private fun online(id: String, title: String, artist: String) = RemoteTrack(
        sourceId = id,
        sourceUrl = "https://www.youtube.com/watch?v=$id",
        title = title,
        artist = artist,
        backend = StreamSource.NEWPIPE,
    )

    private fun candidate(id: String, title: String, artist: String) = RecommendationCandidate(
        remoteId = id,
        title = title,
        artists = listOf(artist),
        source = RecommendationSource.YOUTUBE_MUSIC,
        providerRank = 0,
    )

    @Test
    fun `seeds follow the artists the playlist repeats`() {
        val seeds = playlistRecommendationSeeds(
            tracks = listOf(
                song(1, "Kiara", "Bonobo"),
                song(2, "Kerala", "Bonobo"),
                song(3, "Says", "Nils Frahm"),
            ),
            onlineTracks = emptyList(),
        )

        assertEquals(listOf("Bonobo", "Nils Frahm"), seeds.map { it.artist })
        assertEquals("Kiara", seeds.first().title)
        assertEquals(1L, seeds.first().localSongId)
    }

    @Test
    fun `seeds skip blank credits and fill the round from the artists there are`() {
        val seeds = playlistRecommendationSeeds(
            tracks = listOf(
                song(1, "One", ""),
                song(2, "Two", "Autechre"),
            ),
            onlineTracks = listOf(online("abc", "Three", "Autechre")),
            limit = 3,
        )

        assertEquals(listOf("Two", "Three"), seeds.map { it.title })
        assertNull(seeds.first().videoId)
    }

    @Test
    fun `seeds walk to the next artists when the rail refreshes`() {
        val tracks = (1..6).map { song(it.toLong(), "Song $it", "Artist $it") }

        val first = playlistRecommendationSeeds(tracks = tracks, onlineTracks = emptyList(), limit = 2, offset = 0)
        val second = playlistRecommendationSeeds(tracks = tracks, onlineTracks = emptyList(), limit = 2, offset = 2)
        val wrapped = playlistRecommendationSeeds(tracks = tracks, onlineTracks = emptyList(), limit = 2, offset = 6)

        assertEquals(listOf("Song 1", "Song 2"), first.map { it.title })
        assertEquals(listOf("Song 3", "Song 4"), second.map { it.title })
        assertEquals(first.map { it.title }, wrapped.map { it.title })
    }

    @Test
    fun `a short playlist keeps its seeds whatever the round`() {
        val tracks = listOf(song(1, "Kiara", "Bonobo"), song(2, "Says", "Nils Frahm"))

        val roundThree = playlistRecommendationSeeds(tracks = tracks, onlineTracks = emptyList(), limit = 2, offset = 6)

        assertEquals(listOf("Bonobo", "Nils Frahm"), roundThree.map { it.artist })
    }

    @Test
    fun `a one-artist playlist seeds its next songs on every refresh`() {
        val tracks = (1..5).map { song(it.toLong(), "Song $it", "Mongopsy") }

        val rounds = (0..2).map { round ->
            playlistRecommendationSeeds(tracks = tracks, onlineTracks = emptyList(), limit = 2, offset = round * 2).map { it.title }
        }

        assertEquals(listOf(listOf("Song 1", "Song 2"), listOf("Song 3", "Song 4"), listOf("Song 5", "Song 1")), rounds)
    }

    @Test
    fun `a single song is never seeded twice in one round`() {
        val seeds = playlistRecommendationSeeds(tracks = listOf(song(1, "Kiara", "Bonobo")), onlineTracks = emptyList(), limit = 2)

        assertEquals(listOf("Kiara"), seeds.map { it.title })
    }

    @Test
    fun `seeds carry an online track's source url and known video id`() {
        val track = online("vid1", "Three", "Autechre")
            .copy(youtubeInfo = YouTubeMusicResultInfo(videoId = "vid1"))
        val seeds = playlistRecommendationSeeds(tracks = emptyList(), onlineTracks = listOf(track))

        assertEquals("vid1", seeds.single().videoId)
        assertEquals("https://www.youtube.com/watch?v=vid1", seeds.single().sourceUrl)
    }

    @Test
    fun `merge round-robins seeds and skips what the playlist already has`() {
        val merged = mergeRecommendationCandidates(
            batches = listOf(
                listOf(candidate("a1", "Alpha", "A"), candidate("a2", "Beta", "A")),
                listOf(candidate("b1", "Gamma", "B"), candidate("a1", "Alpha", "A")),
            ),
            excludedKeys = setOf(recommendationIdentityKey("A", "Beta")),
            excludedIds = setOf("b1"),
            limit = 10,
        )

        assertEquals(listOf("a1"), merged.map { it.remoteId })
    }

    @Test
    fun `merge stops at the limit without duplicates`() {
        val batch = (1..4).map { candidate("id$it", "Song $it", "Artist $it") }
        val merged = mergeRecommendationCandidates(
            batches = listOf(batch, batch),
            excludedKeys = emptySet(),
            excludedIds = emptySet(),
            limit = 3,
        )

        assertEquals(3, merged.size)
        assertEquals(merged.map { it.remoteId }.distinct().size, merged.size)
    }

    @Test
    fun `merge drops candidates without an id or title`() {
        val merged = mergeRecommendationCandidates(
            batches = listOf(listOf(candidate("", "Song", "Artist"), candidate("id", " ", "Artist"))),
            excludedKeys = emptySet(),
            excludedIds = emptySet(),
            limit = 10,
        )

        assertTrue(merged.isEmpty())
    }
}

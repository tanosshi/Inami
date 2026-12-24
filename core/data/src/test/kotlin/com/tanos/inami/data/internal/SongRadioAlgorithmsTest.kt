package com.tanos.inami.data.internal

import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.LastFmRecommendationMode
import com.tanos.inami.model.LastFmSignalBundle
import com.tanos.inami.model.LastFmTrackIdentity
import com.tanos.inami.model.RecommendationContentType
import com.tanos.inami.model.RecommendationSource
import com.tanos.inami.model.RecommendationSeed
import com.tanos.inami.model.RecommendationRejectionReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongRadioAlgorithmsTest {
    @Test
    fun `supported YouTube URLs resolve to one canonical video ID`() {
        val id = "j1DnOm0DdQU"

        assertEquals(id, youtubeVideoId("https://music.youtube.com/watch?v=$id"))
        assertEquals(id, youtubeVideoId("https://www.youtube.com/watch?v=$id"))
        assertEquals(id, youtubeVideoId("https://youtu.be/$id"))
        assertEquals(id, youtubeVideoId(id))
        assertNull(youtubeVideoId("https://notyoutube.com/watch?v=$id"))
    }

    @Test
    fun `candidate preparation removes seed duplicates and skips but preserves versions`() {
        val seed = RecommendationSeed("seedVideo01", "Song", "Artist")
        val result = prepareRadioCandidates(
            seed = seed,
            candidates = listOf(
                candidate("seedVideo01", "Song"),
                candidate("duplicate01", "Other"),
                candidate("duplicate01", "Other mirror"),
                candidate("sameTrack01", "Blue"),
                candidate("sameTrack02", "Blue"),
                candidate("liveTrack01", "Blue (Live)"),
                candidate("skipped0001", "Skipped"),
            ),
            alreadyEmitted = emptySet(),
            skipped = setOf("skipped0001"),
            recentArtists = emptyList(),
        )

        assertEquals(
            listOf("duplicate01", "sameTrack01", "liveTrack01"),
            result.map(RecommendationCandidate::remoteId),
        )
    }

    @Test
    fun `artist spacing only moves within small provider window`() {
        val seed = RecommendationSeed("seedVideo01", "Seed", "Seed artist")
        val result = prepareRadioCandidates(
            seed = seed,
            candidates = listOf(
                candidate("track000001", "One", "Artist A"),
                candidate("track000002", "Two", "Artist A"),
                candidate("track000003", "Three", "Artist A"),
                candidate("track000004", "Four", "Artist B"),
            ),
            alreadyEmitted = emptySet(),
            skipped = emptySet(),
            recentArtists = emptyList(),
        )

        assertEquals(
            listOf("track000001", "track000002", "track000004", "track000003"),
            result.map(RecommendationCandidate::remoteId),
        )
    }

    @Test
    fun `diagnostic preparation reports every rejected item`() {
        val seed = RecommendationSeed("seedVideo01", "Seed", "Artist")
        val result = prepareRadioCandidatesWithDiagnostics(
            seed = seed,
            candidates = listOf(
                candidate("seedVideo01", "Seed"),
                candidate("track000001", "Accepted"),
                candidate("track000001", "Duplicate video"),
                candidate("track000002", "Accepted"),
                candidate("skipped0001", "Skipped"),
            ),
            alreadyEmitted = emptySet(),
            skipped = setOf("skipped0001"),
            recentArtists = emptyList(),
        )

        assertEquals(listOf("track000001"), result.candidates.map(RecommendationCandidate::remoteId))
        assertEquals(
            listOf(
                RecommendationRejectionReason.SEED_TRACK,
                RecommendationRejectionReason.DUPLICATE_VIDEO_ID,
                RecommendationRejectionReason.DUPLICATE_TRACK,
                RecommendationRejectionReason.SKIPPED,
            ),
            result.rejectedItems.map { it.reason },
        )
    }

    @Test
    fun `LastFm refinement keeps first result stable and bounds promotion`() {
        val candidates = listOf(
            candidate("track000001", "One", "Artist A"),
            candidate("track000002", "Two", "Artist B"),
            candidate("track000003", "Three", "Artist C"),
            candidate("track000004", "Four", "Artist D"),
            candidate("track000005", "Loved", "Artist E"),
        )
        val result = rerankRadioCandidates(
            candidates = candidates,
            signals = LastFmSignalBundle(
                mode = LastFmRecommendationMode.CONNECTED_ACCOUNT,
                topTracks = setOf(LastFmTrackIdentity("Loved", "Artist E")),
            ),
        )

        assertEquals("track000001", result.first().remoteId)
        assertEquals("track000005", result[1].remoteId)
    }

    @Test
    fun `LastFm score adjustment reports applied signals`() {
        val candidate = candidate("track000001", "Loved", "Artist E")
        val adjustment = lastFmScoreAdjustment(
            candidate,
            LastFmSignalBundle(
                mode = LastFmRecommendationMode.CONNECTED_ACCOUNT,
                topArtists = setOf("Artist E"),
                topTracks = setOf(LastFmTrackIdentity("Loved", "Artist E")),
                recentTracks = setOf(LastFmTrackIdentity("Loved", "Artist E")),
            ),
        )

        assertEquals(0.08f, adjustment, 0.0001f)
    }

    @Test
    fun `cleaned rows take new names, keep split credits and lose dropped rows`() {
        val catalogSong = candidate("catalog0001", "Not Just a Machine - Kara")
            .copy(artists = listOf("One", "Two"), contentType = RecommendationContentType.SONG)
        val rows = listOf(candidate("upload00001", "TOKYOPILL - text me...", "Shinescythe"), candidate("talk0000001", "Talk"), catalogSong)

        val cleaned = rows.cleanedBy { tracks ->
            assertEquals(listOf(null, null, "song"), tracks.map { it.youtubeInfo?.resultType })
            tracks.filterNot { it.sourceId == "talk0000001" }
                .map { if (it.sourceId == "upload00001") it.copy(artist = "TOKYOPILL", title = "text me...") else it }
        }

        assertEquals(listOf(rows[0].copy(title = "text me...", artists = listOf("TOKYOPILL")), catalogSong), cleaned)
    }

    private fun candidate(
        id: String,
        title: String,
        artist: String = "Artist",
    ) = RecommendationCandidate(
        remoteId = id,
        title = title,
        artists = listOf(artist),
        source = RecommendationSource.YOUTUBE_MUSIC,
        providerRank = 0,
    )
}

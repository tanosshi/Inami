package com.tanos.inami.data.internal

import com.tanos.inami.model.BoredSignal
import com.tanos.inami.model.GenrePlayCount
import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationAlgorithmsTest {

    @Test
    fun `bored detector covers priority and every threshold`() {
        val cases = listOf(
            intArrayOf(0, 0, 0, 0) to BoredSignal.NONE,
            intArrayOf(3, 0, 0, 0) to BoredSignal.CONSECUTIVE_SKIPS,
            intArrayOf(0, 300_001, 0, 0) to BoredSignal.LONG_IDLE,
            intArrayOf(0, 0, 4, 0) to BoredSignal.REPEAT_LOOP,
            intArrayOf(0, 0, 0, 180_001) to BoredSignal.LONG_PAUSE,
            intArrayOf(3, 300_001, 4, 180_001) to BoredSignal.CONSECUTIVE_SKIPS,
        )
        cases.forEach { (values, expected) ->
            assertEquals(expected, BoredDetector.evaluate(values[0], values[1].toLong(), values[2], values[3].toLong()))
        }
    }

    @Test
    fun `tag cloud normalizes against the most played genre`() {
        val tags = TagCloudBuilder.build(listOf(GenrePlayCount("Rock", 20), GenrePlayCount("Jazz", 5)))
        assertEquals(listOf(1f, .25f), tags.map { it.weight })
        assertEquals(emptyList<Any>(), TagCloudBuilder.build(emptyList()))
    }

    @Test
    fun `genre recommender filters ranks limits and explains candidates`() {
        val songs = listOf(
            song(1, "Genre match", "Other", listOf("ROCK")),
            song(2, "Artist match", "Known", emptyList()),
            song(3, "No match", "Other", listOf("Jazz")),
        )
        val ranked = GenreRecommender.rank(
            candidates = songs,
            topGenres = listOf("rock"),
            coPlayedArtists = setOf("known"),
            playCountByTrack = mapOf(1L to 1, 2L to 10),
            limit = 2,
        )

        assertEquals(listOf(1L, 2L), ranked.map { it.trackId })
        assertTrue(ranked[0].reason.contains("rock"))
        assertTrue(ranked[1].reason.contains("artist"))
        assertEquals(emptyList<Any>(), GenreRecommender.rank(songs, emptyList(), emptySet(), emptyMap(), 10))
    }

    @Test
    fun `daily score handles empty mixed unknown and clamped skip rates`() {
        val empty = DailyScoreCalculator.calculate(emptyList(), 0f, "2026-01-01")
        assertEquals(0, empty.energy)
        assertEquals(emptyList<String>(), empty.topGenres)

        val histogram = listOf(GenrePlayCount("Metal", 3), GenrePlayCount("Ambient", 1), GenrePlayCount("Unknown", 2))
        val normal = DailyScoreCalculator.calculate(histogram, .5f, "2026-01-01")
        assertEquals(listOf("Metal", "Unknown", "Ambient"), normal.topGenres)
        assertEquals(100, normal.mainstream)
        assertTrue(normal.energy in 0..100)
        assertTrue(DailyScoreCalculator.calculate(histogram, 2f).energy <= normal.energy)
    }

    private fun song(id: Long, title: String, artist: String, genres: List<String>) = Song(
        id = id,
        title = title,
        artist = artist,
        album = "Album",
        durationMs = 1,
        genres = genres,
        sourceUri = "content://song/$id",
    )
}

package com.tanos.inami.data.history

import com.tanos.inami.data.RediscoveryPick
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RediscoverCuratorTest {

    @Test
    fun `songs off the current taste stay a minority and never lead the row`() {
        val taste = ListeningTaste.from(mapOf(PLAYED to 50), mapOf(PLAYED to SongFacets("current", setOf("rock"))), emptyMap())
        val facets = HashMap<Long, SongFacets>()
        val candidates = (1L..10L).map { id ->
            facets[id] = SongFacets("rock$id", setOf("rock"))
            pick(id, score = 0.4)
        } + (11L..30L).map { id ->
            facets[id] = SongFacets("ambient$id", setOf("ambient"))
            pick(id, score = 1.0)
        }

        val row = RediscoverCurator.select(RediscoverCurator.score(candidates, taste, facets), emptyMap(), NOW, Random(7), limit = 12)

        val detours = row.filter { it.songId > 10L }
        assertEquals(12, row.size)
        assertEquals(2, detours.size)
        assertTrue(row.take(3).all { it.songId <= 10L })
    }

    @Test
    fun `a favourite artist counts even without genre tags`() {
        val taste = ListeningTaste.from(mapOf(PLAYED to 20), mapOf(PLAYED to SongFacets("artist", emptySet())), emptyMap())

        assertTrue(taste.isOnTaste(SongFacets("artist", emptySet())))
        assertTrue(!taste.isOnTaste(SongFacets("stranger", emptySet())))
    }

    @Test
    fun `scrobbles of songs outside the library still shape the taste`() {
        val taste = ListeningTaste.from(emptyMap(), emptyMap(), mapOf("artist" to 30))

        assertTrue(taste.isOnTaste(SongFacets("artist", setOf("jazz"))))
    }

    @Test
    fun `songs shown lately make room for others`() {
        val candidates = (1L..40L).map { pick(it, score = 0.8) }
        val scored = RediscoverCurator.score(candidates, ListeningTaste.Empty, emptyMap())
        val first = RediscoverCurator.select(scored, emptyMap(), NOW, Random(1), limit = 6)

        val next = RediscoverCurator.select(scored, first.associate { it.songId to NOW }, NOW + DAY, Random(2), limit = 6)

        assertTrue(first.map { it.songId }.intersect(next.map { it.songId }.toSet()).isEmpty())
    }

    @Test
    fun `one artist never fills the row while others are available`() {
        val facets = (1L..20L).associateWith { id -> SongFacets(if (id <= 10L) "same" else "other$id", emptySet()) }
        val candidates = (1L..20L).map { pick(it, score = if (it <= 10L) 1.0 else 0.3) }

        val row = RediscoverCurator.select(RediscoverCurator.score(candidates, ListeningTaste.Empty, facets), emptyMap(), NOW, Random(3), limit = 8)

        assertEquals(1, row.count { it.songId <= 10L })
    }

    private fun pick(songId: Long, score: Double) =
        RediscoveryPick(songId, plays = 10, lastPlayedEpochSec = NOW - 200 * DAY, score = score, fromLastFm = false)

    private companion object {
        const val PLAYED = 1_000L
        const val DAY = 86_400L
        const val NOW = 1_760_000_000L
    }
}

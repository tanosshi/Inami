package com.tanos.inami.data.internal

import com.tanos.inami.data.SmartShuffleHistoryItem
import com.tanos.inami.data.SmartShufflePlanRequest
import com.tanos.inami.data.SmartShuffleQueueItem
import com.tanos.inami.data.SmartShuffleReason
import com.tanos.inami.data.SmartShuffleScope
import com.tanos.inami.data.SmartShuffleSourceType
import com.tanos.inami.database.SmartShuffleTransitionEntity
import kotlin.system.measureTimeMillis
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartShufflePlannerTest {
    @Test
    fun onePlayAtThisHourCannotStandInForAHabit() {
        val fluke = normaliseHabitAffinity(mapOf(7L to 0.95))
        assertTrue(fluke.getValue(7L) < 0.4)

        val habit = normaliseHabitAffinity(mapOf(7L to 12.0, 8L to 3.0))
        assertTrue(habit.getValue(7L) > 0.8)
        assertEquals(3.0 / 14.0, habit.getValue(8L), 0.01)
        assertTrue(normaliseHabitAffinity(mapOf(1L to 200.0)).getValue(1L) > 0.95)

        assertTrue(normaliseHabitAffinity(emptyMap()).isEmpty())
        assertTrue(normaliseHabitAffinity(mapOf(7L to 0.0)).isEmpty())
        assertTrue(normaliseHabitAffinity(mapOf(7L to -2.0)).isEmpty())
    }

    @Test
    fun orderContainsEveryIndexOnceAndPreservesTraversal() {
        val request = request(
            queue = (0 until 100).map(::item),
            current = 3,
            played = listOf(0, 2),
            pinned = listOf(8, 7),
            seed = 41,
        )

        val plan = SmartShufflePlanner.plan(request, emptyMap(), emptyMap(), NOW)

        assertEquals(listOf(0, 2, 3, 8, 7), plan.orderedQueueIndices.take(5))
        assertEquals(100, plan.orderedQueueIndices.size)
        assertEquals(100, plan.orderedQueueIndices.toSet().size)
        assertEquals(50, plan.smartPrefixLength)
        assertEquals(SmartShuffleReason.MANUAL_PIN, plan.reasonsByQueueIndex[8])
    }

    @Test
    fun seedMakesPlanDeterministicButNotConstant() {
        val queue = (0 until 80).map(::item)
        val first = SmartShufflePlanner.plan(request(queue, seed = 9), emptyMap(), emptyMap(), NOW)
        val repeated = SmartShufflePlanner.plan(request(queue, seed = 9), emptyMap(), emptyMap(), NOW)
        val different = SmartShufflePlanner.plan(request(queue, seed = 10), emptyMap(), emptyMap(), NOW)

        assertArrayEquals(first.orderedQueueIndices, repeated.orderedQueueIndices)
        assertNotEquals(first.orderedQueueIndices.toList(), different.orderedQueueIndices.toList())
    }

    @Test
    fun transitionAndGenreSignalsAreExplainable() {
        val queue = listOf(
            item(0, songId = 1, artist = "A", genres = setOf("Rock")),
            item(1, songId = 2, artist = "B", genres = setOf("Rock")),
        )
        val transitions = mapOf(
            2L to SmartShuffleTransitionEntity(
                fromSongId = 1,
                toSongId = 2,
                completedTransitions = 8,
                lastObservedAt = NOW,
            ),
        )

        val plan = SmartShufflePlanner.plan(request(queue, seed = 2), emptyMap(), transitions, NOW)

        assertEquals(1, plan.orderedQueueIndices[1])
        assertEquals(SmartShuffleReason.TRANSITION, plan.reasonsByQueueIndex[1])
    }

    @Test
    fun recentTrackIsRejectedWhileAlternativeExists() {
        val queue = listOf(item(0, 1), item(1, 2), item(2, 3))
        val history = listOf(
            SmartShuffleHistoryItem(2, "local:2", "B", null, NOW - 1_000),
        )
        val plan = SmartShufflePlanner.plan(
            request(queue, seed = 3, history = history),
            emptyMap(),
            emptyMap(),
            NOW,
        )

        assertEquals(2, plan.orderedQueueIndices[1])
    }

    @Test
    fun smallArtistScopeRelaxesArtistSpacingInsteadOfStopping() {
        val queue = (0 until 5).map { item(it, artist = "One Artist", album = "Album " + it) }
        val plan = SmartShufflePlanner.plan(request(queue, seed = 5), emptyMap(), emptyMap(), NOW)

        assertEquals(5, plan.orderedQueueIndices.size)
        assertEquals(4, plan.smartPrefixLength)
    }

    @Test
    fun unavailableItemsStayOutOfSmartPrefixButRemainInPermutation() {
        val queue = listOf(
            item(0),
            item(1),
            item(2, playable = false, unavailable = true),
        )
        val plan = SmartShufflePlanner.plan(request(queue, seed = 7), emptyMap(), emptyMap(), NOW)

        assertEquals(1, plan.smartPrefixLength)
        assertEquals(2, plan.orderedQueueIndices.last())
    }

    @Test
    fun tenThousandItemPlanningStaysBounded() {
        val queue = (0 until 10_000).map(::item)
        var size = 0
        val elapsed = measureTimeMillis {
            val plan = SmartShufflePlanner.plan(request(queue, seed = 11), emptyMap(), emptyMap(), NOW)
            size = plan.orderedQueueIndices.size
            assertEquals(50, plan.smartPrefixLength)
            assertTrue(plan.reasonsByQueueIndex.size <= SmartShufflePlanner.SMART_WINDOW_SIZE)
        }

        assertEquals(10_000, size)
        println("smart-shuffle-plan tracks=10000 durationMs=$elapsed")
        assertTrue("Planning took " + elapsed + "ms", elapsed < 1_500)
    }

    @Test
    fun thousandItemPlanningStaysWithinInteractiveBudget() {
        val queue = (0 until 1_000).map(::item)
        val elapsed = measureTimeMillis {
            val plan = SmartShufflePlanner.plan(request(queue, seed = 13), emptyMap(), emptyMap(), NOW)
            assertEquals(1_000, plan.orderedQueueIndices.size)
            assertEquals(SmartShufflePlanner.SMART_WINDOW_SIZE, plan.smartPrefixLength)
            assertTrue(plan.reasonsByQueueIndex.size <= SmartShufflePlanner.SMART_WINDOW_SIZE)
        }

        println("smart-shuffle-plan tracks=1000 durationMs=$elapsed")
        assertTrue("Planning took " + elapsed + "ms", elapsed < 750)
    }

    @Test
    fun fiftyThousandItemPlanningKeepsCandidateWindowBounded() {
        val queue = (0 until 50_000).map(::item)
        val elapsed = measureTimeMillis {
            val plan = SmartShufflePlanner.plan(request(queue, seed = 17), emptyMap(), emptyMap(), NOW)
            assertEquals(50_000, plan.orderedQueueIndices.size)
            assertEquals(SmartShufflePlanner.SMART_WINDOW_SIZE, plan.smartPrefixLength)
            assertTrue(plan.reasonsByQueueIndex.size <= SmartShufflePlanner.MAX_CANDIDATE_COUNT)
        }

        println("smart-shuffle-plan tracks=50000 durationMs=$elapsed")
        assertTrue("Planning took " + elapsed + "ms", elapsed < 5_000)
    }

    @Test
    fun fallbackUsesRecencyAwareCandidateAndReturnsLocalSong() {
        val seed = item(0, songId = 1, artist = "A")
        val recent = listOf(SmartShuffleHistoryItem(2, "local:2", "B", null, NOW))
        val candidates = listOf(signal(2, "B"), signal(3, "C"))

        val selected = SmartShufflePlanner.selectFallback(
            seed = seed,
            candidates = candidates,
            transitions = emptyMap(),
            recentHistory = recent,
            randomSeed = 4,
            nowEpochMs = NOW,
        )

        assertEquals(3L, selected?.songId)
    }

    @Test
    fun songsUsuallyPlayedNowAreChosenMoreOften() {
        val queue = listOf(item(0, artist = "Seed", album = "S"), item(1, artist = "B", album = "X"), item(2, artist = "C", album = "Y"))
        val habits = SmartShuffleHabits(timeAffinity = mapOf(3L to 1.0), skipRates = emptyMap(), skipAware = false)

        val picksOfHabitSong = (1L..400L).count { seed ->
            SmartShufflePlanner.plan(request(queue, seed = seed), emptyMap(), emptyMap(), NOW, habits)
                .orderedQueueIndices[1] == 2
        }

        assertTrue("picked $picksOfHabitSong of 400", picksOfHabitSong > 240)
    }

    @Test
    fun skipAwareRankingAvoidsSongsThatAreUsuallySkipped() {
        val queue = listOf(item(0, artist = "Seed", album = "S"), item(1, artist = "B", album = "X"), item(2, artist = "C", album = "Y"))
        val skipped = SmartShuffleHabits(timeAffinity = emptyMap(), skipRates = mapOf(3L to 1.0), skipAware = true)
        val ignored = skipped.copy(skipAware = false)

        fun picksOfSkippedSong(habits: SmartShuffleHabits) = (1L..400L).count { seed ->
            SmartShufflePlanner.plan(request(queue, seed = seed), emptyMap(), emptyMap(), NOW, habits)
                .orderedQueueIndices[1] == 2
        }

        assertTrue(picksOfSkippedSong(skipped) < 100)
        assertTrue(picksOfSkippedSong(ignored) > 120)
    }

    @Test
    fun loudnessJumpIsDeferredWhileSmootherSongsExist() {
        val queue = listOf(
            item(0, loudness = -8.0),
            item(1, loudness = -27.0),
            item(2, loudness = -10.0),
            item(3, loudness = -11.0),
        )

        val quietNext = (1L..200L).count { seed ->
            SmartShufflePlanner.plan(request(queue, seed = seed), emptyMap(), emptyMap(), NOW)
                .orderedQueueIndices[1] == 1
        }

        assertEquals(0, quietNext)
    }

    @Test
    fun intenseGenreNeverFallsStraightIntoAmbient() {
        val queue = listOf(
            item(0, genres = setOf("Metal")),
            item(1, genres = setOf("Ambient")),
            item(2, genres = setOf("Hard Rock")),
            item(3, genres = setOf("Alternative")),
        )

        val ambientNext = (1L..200L).count { seed ->
            SmartShufflePlanner.plan(request(queue, seed = seed), emptyMap(), emptyMap(), NOW)
                .orderedQueueIndices[1] == 1
        }

        assertEquals(0, ambientNext)
    }

    @Test
    fun genreNamesMapToEnergyTiers() {
        assertEquals(3.0, SmartShuffleIntensityRules.energyTier(listOf("Drum & Bass"))!!, 0.0)
        assertEquals(1.0, SmartShuffleIntensityRules.energyTier(listOf("Soft Rock"))!!, 0.0)
        assertEquals(1.0, SmartShuffleIntensityRules.energyTier(listOf("Trip-Hop"))!!, 0.0)
        assertEquals(0.0, SmartShuffleIntensityRules.energyTier(listOf("Dark Ambient"))!!, 0.0)
        assertEquals(1.5, SmartShuffleIntensityRules.energyTier(listOf("Ambient", "Techno"))!!, 0.0)
        assertEquals(null, SmartShuffleIntensityRules.energyTier(listOf("Unknown", "")))
    }

    private fun request(
        queue: List<SmartShuffleQueueItem>,
        current: Int = 0,
        played: List<Int> = emptyList(),
        pinned: List<Int> = emptyList(),
        seed: Long,
        history: List<SmartShuffleHistoryItem> = emptyList(),
    ) = SmartShufflePlanRequest(
        queue = queue,
        currentQueueIndex = current,
        playedQueueIndices = played,
        pinnedNextIndices = pinned,
        scope = SmartShuffleScope.LIBRARY,
        recentHistory = history,
        queueGeneration = 1,
        stableQueueId = "queue",
        seed = seed,
    )

    private fun item(
        index: Int,
        songId: Long = index.toLong() + 1,
        artist: String = "Artist " + index,
        album: String? = "Album " + index / 2,
        genres: Set<String> = emptySet(),
        playable: Boolean = true,
        unavailable: Boolean = false,
        loudness: Double? = null,
    ) = SmartShuffleQueueItem(
        queueIndex = index,
        stableQueueId = "local:" + songId,
        localSongId = songId,
        sourceType = SmartShuffleSourceType.LOCAL,
        title = "Song " + index,
        artists = listOf(artist),
        albumArtist = artist,
        album = album,
        genres = genres,
        year = 2000 + index % 20,
        durationMs = 180_000L + index,
        folderKey = "folder:" + index / 5,
        isPlayable = playable,
        isUnavailable = unavailable,
        wasManuallyPinned = false,
        loudnessLufs = loudness,
    )

    private fun signal(songId: Long, artist: String) = SmartShuffleSignalCandidate(
        songId = songId,
        title = "Song " + songId,
        artist = artist,
        albumArtist = null,
        album = null,
        year = null,
        durationMs = null,
        folderKey = null,
        isFavourite = false,
        playCount = 0,
        lastPlayedAt = null,
        earlySkipCount = 0,
        genreIds = emptySet(),
        playlistIds = emptySet(),
    )

    private companion object {
        const val NOW = 1_800_000_000_000L
    }
}

package com.tanos.inami.data.internal

import com.tanos.inami.data.SmartShuffleHistoryItem
import com.tanos.inami.data.analysis.percussiveImpact
import com.tanos.inami.data.SmartShufflePlanRequest
import com.tanos.inami.data.SmartShuffleQueueItem
import com.tanos.inami.data.SmartShuffleReason
import com.tanos.inami.data.SmartShuffleScope
import com.tanos.inami.data.SmartShuffleSourceType
import com.tanos.inami.database.SmartShuffleTransitionEntity
import kotlin.math.abs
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
            queue = (0 until 100).map { index -> item(index, loudness = -26.0 + (index % 30) * 0.6) },
            current = 3,
            played = listOf(0, 2),
            pinned = listOf(8, 7),
            seed = 41,
        )

        val plan = SmartShufflePlanner.plan(request, emptyMap(), emptyMap(), NOW)

        assertEquals(listOf(0, 2, 3, 8, 7), plan.orderedQueueIndices.take(5))
        assertEquals(100, plan.orderedQueueIndices.size)
        assertEquals(100, plan.orderedQueueIndices.toSet().size)
        assertEquals(95, plan.smartPrefixLength)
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
        val queue = listOf(
            item(0, 1, loudness = -12.0),
            item(1, 2, loudness = -12.0),
            item(2, 3, loudness = -12.0),
        )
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
        val queue = (0 until 5).map { index ->
            item(index, artist = "One Artist", album = "Album " + index, loudness = -12.0)
        }
        val plan = SmartShufflePlanner.plan(request(queue, seed = 5), emptyMap(), emptyMap(), NOW)

        assertEquals(5, plan.orderedQueueIndices.size)
        assertEquals(4, plan.smartPrefixLength)
    }

    @Test
    fun unavailableItemsStayOutOfSmartPrefixButRemainInPermutation() {
        val queue = listOf(
            item(0, loudness = -12.0),
            item(1, loudness = -12.0),
            item(2, playable = false, unavailable = true),
        )
        val plan = SmartShufflePlanner.plan(request(queue, seed = 7), emptyMap(), emptyMap(), NOW)

        assertEquals(1, plan.smartPrefixLength)
        assertEquals(2, plan.orderedQueueIndices.last())
    }

    @Test
    fun tenThousandItemPlanningStaysBounded() {
        val queue = (0 until 10_000).map { index -> item(index, loudness = -26.0 + (index % 30) * 0.6) }
        var size = 0
        val elapsed = measureTimeMillis {
            val plan = SmartShufflePlanner.plan(request(queue, seed = 11), emptyMap(), emptyMap(), NOW)
            size = plan.orderedQueueIndices.size
            assertEquals(9_999, plan.smartPrefixLength)
            assertTrue(plan.reasonsByQueueIndex.size <= SmartShufflePlanner.SCORED_PLACEMENTS)
        }

        assertEquals(10_000, size)
        println("smart-shuffle-plan tracks=10000 durationMs=$elapsed")
        assertTrue("Planning took " + elapsed + "ms", elapsed < 1_500)
    }

    @Test
    fun thousandItemPlanningStaysWithinInteractiveBudget() {
        val queue = (0 until 1_000).map { index -> item(index, loudness = -26.0 + (index % 30) * 0.6) }
        val elapsed = measureTimeMillis {
            val plan = SmartShufflePlanner.plan(request(queue, seed = 13), emptyMap(), emptyMap(), NOW)
            assertEquals(1_000, plan.orderedQueueIndices.size)
            assertEquals(999, plan.smartPrefixLength)
            assertTrue(plan.reasonsByQueueIndex.size <= SmartShufflePlanner.SCORED_PLACEMENTS)
        }

        println("smart-shuffle-plan tracks=1000 durationMs=$elapsed")
        assertTrue("Planning took " + elapsed + "ms", elapsed < 750)
    }

    @Test
    fun fiftyThousandItemPlanningKeepsCandidateWindowBounded() {
        val queue = (0 until 50_000).map { index -> item(index, loudness = -26.0 + (index % 30) * 0.6) }
        val elapsed = measureTimeMillis {
            val plan = SmartShufflePlanner.plan(request(queue, seed = 17), emptyMap(), emptyMap(), NOW)
            assertEquals(50_000, plan.orderedQueueIndices.size)
            assertEquals(49_999, plan.smartPrefixLength)
            assertTrue(plan.reasonsByQueueIndex.size <= SmartShufflePlanner.SCORED_PLACEMENTS)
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
        val queue = listOf(
            item(0, artist = "Seed", album = "S", loudness = -12.0),
            item(1, artist = "B", album = "X", loudness = -12.0),
            item(2, artist = "C", album = "Y", loudness = -12.0),
        )
        val habits = SmartShuffleHabits(timeAffinity = mapOf(3L to 1.0), skipRates = emptyMap(), skipAware = false)

        val picksOfHabitSong = (1L..400L).count { seed ->
            SmartShufflePlanner.plan(request(queue, seed = seed), emptyMap(), emptyMap(), NOW, habits)
                .orderedQueueIndices[1] == 2
        }

        assertTrue("picked $picksOfHabitSong of 400", picksOfHabitSong > 240)
    }

    @Test
    fun skipAwareRankingAvoidsSongsThatAreUsuallySkipped() {
        val queue = listOf(
            item(0, artist = "Seed", album = "S", loudness = -12.0),
            item(1, artist = "B", album = "X", loudness = -12.0),
            item(2, artist = "C", album = "Y", loudness = -12.0),
        )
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
    fun tasteEnergyMapsToAStep() {
        assertEquals(0, SmartShuffleTaste(energy = 0.0, tired = false).energyStep)
        assertEquals(2, SmartShuffleTaste(energy = 0.6, tired = false).energyStep)
        assertEquals(3, SmartShuffleTaste(energy = 1.0, tired = false).energyStep)
        assertEquals(null, SmartShuffleTaste.NONE.energyStep)
    }

    @Test
    fun noBigEnergyJumpsInADenseLibrary() {
        val queue = buildList {
            add(item(0, loudness = -17.7))
            (1 until 60).forEach { index -> add(item(index, loudness = -30.0 + index * 0.35)) }
        }
        val loudness = queue.associate { it.queueIndex to it.loudnessLufs!! }

        (1L..10L).forEach { seed ->
            val order = SmartShufflePlanner.plan(request(queue, seed = seed), emptyMap(), emptyMap(), NOW)
                .orderedQueueIndices
                .drop(1)
                .toList()
            var last = loudness.getValue(0)
            var leaps = 0
            order.forEach { index ->
                val gap = abs(loudness.getValue(index) - last)
                if (gap > 3.0) leaps++
                last = loudness.getValue(index)
            }
            assertTrue("seed $seed made $leaps energy leaps", leaps <= 1)
        }
    }

    @Test
    fun loudTrackIsNotAnsweredByAQuietOneWithoutTempo() {
        val queue = buildList {
            add(item(0, loudness = -17.7))
            (1..20).forEach { add(item(it, loudness = -19.5 - it * 0.25)) }
            add(item(21, loudness = -9.3))
        }
        val signals = mapOf(22L to signal(songId = 22L, artist = "XI", tempoBpm = 100.0, tempoConfidence = 0.07))

        val order = SmartShufflePlanner.plan(request(queue, seed = 3), signals, emptyMap(), NOW)
            .orderedQueueIndices
            .drop(1)
            .toList()

        assertTrue("loud track came in at " + order.indexOf(21), order.indexOf(21) > 5)
    }

    @Test
    fun slowTrackStaysNextToAQuietSongWithoutTempo() {
        val queue = buildList {
            add(item(0, loudness = -17.7))
            (1..10).forEach { add(item(it, loudness = -18.0 - it * 0.2)) }
            add(item(20, loudness = -18.1))
        }
        val signals = mapOf(21L to signal(songId = 21L, artist = "Ichiko Aoba", tempoBpm = 82.0, tempoConfidence = 0.14))

        val order = SmartShufflePlanner.plan(request(queue, seed = 3), signals, emptyMap(), NOW)
            .orderedQueueIndices
            .drop(1)
            .toList()

        assertTrue("slow track came in at " + order.indexOf(20), order.indexOf(20) <= 5)
    }

    @Test
    fun brightnessKeepsShoegazeAwayFromAmbientAtTheSameLevel() {
        val queue = (0 until 12).map { item(it, loudness = -17.3) }
        val signals = buildMap<Long, SmartShuffleSignalCandidate> {
            queue.forEach { queueItem ->
                val bright = queueItem.queueIndex < 4
                val songId = queueItem.localSongId!!
                put(
                    songId,
                    signal(
                        songId,
                        "Artist " + queueItem.queueIndex,
                        92.0,
                        0.2,
                        tempoImpact = if (bright) 0.2 else 0.02,
                        tempoBrightness = if (bright) 0.12 else 0.02,
                    ),
                )
            }
        }

        val order = SmartShufflePlanner.plan(request(queue, current = 0, seed = 21), signals, emptyMap(), NOW)
            .orderedQueueIndices
            .take(5)
            .toList()

        val picked = order.filter { it != 0 }.take(2)
        picked.forEach { index ->
            assertTrue("dark song $index played after the shoegaze track", index < 4)
        }
    }

    @Test
    fun aWallOfGuitarsNeverPlaysNextToSparsePianoAtTheSameLevel() {
        val queue = (0 until 12).map { item(it, loudness = -17.3) }
        val signals = buildMap<Long, SmartShuffleSignalCandidate> {
            queue.forEach { queueItem ->
                val dense = queueItem.queueIndex < 4
                val songId = queueItem.localSongId!!
                put(
                    songId,
                    signal(
                        songId,
                        "Artist " + queueItem.queueIndex,
                        92.0,
                        0.2,
                        tempoImpact = 0.1,
                        tempoBrightness = 0.05,
                        tempoDensity = if (dense) 0.94 else 0.66,
                    ),
                )
            }
        }

        val order = SmartShufflePlanner.plan(request(queue, current = 0, seed = 7), signals, emptyMap(), NOW)
            .orderedQueueIndices
            .take(4)
            .toList()

        val picked = order.filter { it != 0 }.take(2)
        picked.forEach { index ->
            assertTrue("sparse piano $index played after the wall", index < 4)
        }
    }

    @Test
    fun streamCopyOfAQueuedSongWaitsAtTheEnd() {
        val local = item(0, songId = 1, title = "ごめんね ごめんね", artist = "Kikuo", album = "きくおミク2", loudness = -11.0)
        val stream = local.copy(
            queueIndex = 1,
            stableQueueId = "stream:1",
            localSongId = null,
            sourceType = SmartShuffleSourceType.REMOTE,
            artists = listOf("きくお"),
            albumArtist = "きくお",
            album = null,
        )
        val queue = listOf(
            local,
            stream,
            item(2, songId = 3, title = "Another", artist = "Band", album = "Elsewhere", loudness = -12.0),
            item(3, songId = 4, title = "Third", artist = "Other", album = "Somewhere", loudness = -13.0),
        )

        val order = SmartShufflePlanner.plan(request(queue, seed = 6), emptyMap(), emptyMap(), NOW)
            .orderedQueueIndices
            .toList()

        assertEquals(4, order.toSet().size)
        assertTrue("stream copy opened at " + order.indexOf(1), order.indexOf(1) >= 3)
    }

    @Test
    fun sameSongTaggedUnderAnotherArtistSpellingWaitsAtTheEnd() {
        val queue = listOf(
            item(0, songId = 1, title = "ごめんね ごめんね", artist = "Kikuo", album = "きくおミク2", loudness = -11.0),
            item(1, songId = 2, title = "ごめんね ごめんね", artist = "きくお", album = "きくおミク2", loudness = -11.0),
            item(2, songId = 3, title = "Another", artist = "Band", album = "Elsewhere", loudness = -12.0),
            item(3, songId = 4, title = "Third", artist = "Other", album = "Somewhere", loudness = -13.0),
        )

        val order = SmartShufflePlanner.plan(request(queue, seed = 5), emptyMap(), emptyMap(), NOW)
            .orderedQueueIndices
            .toList()

        assertEquals(4, order.toSet().size)
        assertTrue("copy opened at " + order.indexOf(1), order.indexOf(1) >= 3)
    }

    @Test
    fun theOtherFileOfThePlayingSongNeverComesNext() {
        val queue = buildList {
            add(item(0, title = "Where Is My Mind?", artist = "Pixies", album = "Death to the Pixies", loudness = -10.0))
            add(item(1, title = "Where Is My Mind?", artist = "Pixies", album = "Death to the Pixies", loudness = -10.0))
            (2..25).forEach { add(item(it, loudness = -12.0 - it * 0.2)) }
        }

        val order = SmartShufflePlanner.plan(request(queue, current = 0, seed = 4), emptyMap(), emptyMap(), NOW)
            .orderedQueueIndices
            .toList()

        assertEquals(26, order.toSet().size)
        assertNotEquals(1, order[order.indexOf(0) + 1])
    }

    @Test
    fun duplicateFileOfTheSameTrackWaitsAtTheEnd() {
        val queue = listOf(
            item(0, songId = 1, title = "Where Is My Mind?", artist = "Pixies", loudness = -10.0),
            item(1, songId = 2, title = "Where Is My Mind?", artist = "Pixies", loudness = -10.0),
            item(2, songId = 3, title = "Another", artist = "Band", loudness = -12.0),
            item(3, songId = 4, title = "Third", artist = "Other", loudness = -14.0),
        )

        val order = SmartShufflePlanner.plan(request(queue, seed = 3), emptyMap(), emptyMap(), NOW)
            .orderedQueueIndices
            .toList()

        assertEquals(4, order.size)
        assertEquals(4, order.toSet().size)
        assertTrue("duplicate opened at " + order.indexOf(1), order.indexOf(1) >= 3)
        assertNotEquals(0, kotlin.math.abs(order.indexOf(0) - order.indexOf(1)))
    }

    @Test
    fun sameArtistNeverPlaysBackToBack() {
        val queue = buildList {
            add(item(0, artist = "Pixies", loudness = -10.0))
            (1..6).forEach { add(item(it, artist = "Pixies", loudness = -10.0 - it * 0.05)) }
            (7..29).forEach { add(item(it, artist = "Artist " + it, loudness = -10.0 - (it % 10) * 0.1)) }
        }

        (1L..20L).forEach { seed ->
            val order = SmartShufflePlanner.plan(request(queue, seed = seed), emptyMap(), emptyMap(), NOW)
                .orderedQueueIndices
                .toList()
            order.zipWithNext().forEach { (first, second) ->
                val sameArtist = queue[first].artists == queue[second].artists
                assertTrue(
                    "seed $seed placed $first and $second together: " +
                        order.joinToString(",") { queue[it].artists.first() },
                    !sameArtist,
                )
            }
        }
    }

    @Test
    fun percussiveImpactRanksHitsAboveDrift() {
        val rate = 86f
        val ambient = FloatArray(1_200) { index -> 0.01f + 0.0004f * (index % 7) }
        val dance = FloatArray(1_200) { index -> 0.02f + if (index % 21 == 0) 0.6f else 0f }

        val drifting = percussiveImpact(ambient, rate)
        val hitting = percussiveImpact(dance, rate)

        assertTrue("drift=$drifting hits=$hitting", hitting > drifting)
        assertTrue("hits=$hitting", hitting > 0.3f)
        assertEquals(0f, percussiveImpact(FloatArray(0), rate), 0f)
    }

    @Test
    fun hardHittingTrackStaysOutOfACalmStretch() {
        val queue = buildList {
            add(item(0, loudness = -17.7))
            (1..14).forEach { add(item(it, loudness = -17.5 - it * 0.3)) }
            add(item(15, loudness = -14.0))
            (16..24).forEach { add(item(it, loudness = -12.0 - (it - 16) * 0.3)) }
        }
        val signals = buildMap {
            (1..14).forEach { index ->
                put(index.toLong() + 1, signal(index.toLong() + 1, "Ambient", 110.0, 0.2, tempoImpact = 0.05))
            }
            put(16L, signal(16L, "Trance", 110.0, 0.2, tempoImpact = 0.95))
            (16..24).forEach { index ->
                put(index.toLong() + 1, signal(index.toLong() + 1, "Rock", 110.0, 0.2, tempoImpact = 0.5))
            }
        }

        val order = SmartShufflePlanner.plan(request(queue, seed = 7), signals, emptyMap(), NOW)
            .orderedQueueIndices
            .drop(1)
            .toList()

        assertTrue("hard-hitting track came in at " + order.indexOf(15), order.indexOf(15) > 6)
    }

    @Test
    fun quietStretchPlaysBeforeLouderSongs() {
        val queue = buildList {
            add(item(0, loudness = -17.7))
            (1..6).forEach { add(item(it, loudness = -18.0 - it * 0.3)) }
            (7..12).forEach { add(item(it, loudness = -15.0 + (it - 7) * 0.4)) }
            add(item(13, loudness = -9.0))
        }
        val signals = buildMap {
            (1..6).forEach { index ->
                put(index.toLong() + 1, signal(index.toLong() + 1, "Quiet", 96.0, 0.2, tempoImpact = 0.02))
            }
            (7..13).forEach { index ->
                put(index.toLong() + 1, signal(index.toLong() + 1, "Loud", 96.0, 0.2, tempoImpact = 0.4))
            }
        }

        val order = SmartShufflePlanner.plan(request(queue, seed = 5), signals, emptyMap(), NOW)
            .orderedQueueIndices
            .drop(1)
            .toList()

        val opener = order.take(6).map { queue[it].loudnessLufs!! }
        assertTrue("opened with $opener", opener.all { it < -17.5 })
    }

    @Test
    fun calmSongIsAnsweredByCalmSongs() {
        val quiet = (1..5).map { item(it, loudness = -25.0 + it * 0.4) }
        val middle = (6..40).map { item(it, loudness = -18.0 + it * 0.2) }
        val loud = (41..80).map { item(it, loudness = -8.0 + it * 0.02) }
        val queue = listOf(item(0, loudness = -24.6)) + quiet + middle + loud

        (1L..10L).forEach { seed ->
            val order = SmartShufflePlanner.plan(request(queue, seed = seed), emptyMap(), emptyMap(), NOW)
                .orderedQueueIndices
                .drop(1)
            val firstThree = order.take(3).map { queue[it].loudnessLufs!! }
            assertTrue("seed $seed opened with $firstThree", firstThree.all { it < -22.0 })
        }
    }

    @Test
    fun tempoSeparatesSongsThatMatchInLoudness() {
        val queue = buildList {
            add(item(0, songId = 1, loudness = -10.4))
            (1 until 40).forEach { index ->
                add(item(index, songId = index.toLong() + 1, loudness = -10.4))
            }
        }
        val signals = queue.associate { entry ->
            entry.localSongId!! to signal(
                songId = entry.localSongId!!,
                artist = entry.artists.first(),
                tempoBpm = if (entry.queueIndex % 3 == 0) 150.0 else 72.0,
            )
        }

        (1L..20L).forEach { seed ->
            val order = SmartShufflePlanner.plan(request(queue, seed = seed), signals, emptyMap(), NOW)
                .orderedQueueIndices
                .drop(1)
            val fast = order.filter { it % 3 == 0 }
            val slow = order.filter { it % 3 != 0 }
            val crossings = order.zipWithNext().count { (left, right) -> (left % 3 == 0) != (right % 3 == 0) }
            assertTrue("seed $seed lost songs", fast.size + slow.size == order.size)
            assertTrue("seed $seed crossed between tempos $crossings times", crossings <= 1)
        }
    }

    @Test
    fun aLoudSongNeverLeapsToTheQuietEndWhenItsSideRunsOut() {
        val loudness = { index: Int -> -30.0 + index * 1.5 }
        val queue = List(20) { item(it, loudness = loudness(it)) }
        listOf(17, 18, 2, 1).forEach { current ->
            repeat(10) { seed ->
                val order = SmartShufflePlanner.plan(request(queue, current = current, seed = seed.toLong()), emptyMap(), emptyMap(), NOW)
                    .orderedQueueIndices.toList()
                val worst = order.zipWithNext().maxOf { (left, right) -> kotlin.math.abs(loudness(left) - loudness(right)) }
                assertTrue("current $current seed $seed stepped $worst dB in $order", worst <= 6.0)
            }
        }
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
        title: String = "Song " + index,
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
        title = title,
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

    private fun signal(
        songId: Long,
        artist: String,
        tempoBpm: Double? = null,
        tempoConfidence: Double = 0.0,
        tempoImpact: Double? = null,
        tempoBrightness: Double? = null,
        tempoDensity: Double? = null,
    ) = SmartShuffleSignalCandidate(
        tempoBpm = tempoBpm,
        tempoConfidence = tempoConfidence,
        tempoImpact = tempoImpact,
        tempoBrightness = tempoBrightness,
        tempoDensity = tempoDensity,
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
        const val NEAREST_POOL = 6
    }
}

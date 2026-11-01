package com.tanos.inami.playback.freshmix

import com.tanos.inami.playback.freshmix.ListeningStreakTracker.Transition
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FreshMixTest {

    private fun playingTracker(): ListeningStreakTracker =
        ListeningStreakTracker().apply { onIsPlayingChanged(true, 0L) }

    @Test
    fun `early forward skips count in a row`() {
        val tracker = playingTracker()
        assertEquals(1, tracker.onTransition(Transition.FORWARD_SKIP, 5_000)?.skipsInRow)
        assertEquals(2, tracker.onTransition(Transition.FORWARD_SKIP, 9_000)?.skipsInRow)
        assertEquals(3, tracker.onTransition(Transition.FORWARD_SKIP, 12_000)?.skipsInRow)
    }

    @Test
    fun `a skip after listening a while breaks the streak`() {
        val tracker = playingTracker()
        tracker.onTransition(Transition.FORWARD_SKIP, 5_000)
        tracker.onTransition(Transition.FORWARD_SKIP, 10_000)
        assertEquals(0, tracker.onTransition(Transition.FORWARD_SKIP, 70_000)?.skipsInRow)
    }

    @Test
    fun `paused time does not count as listening`() {
        val tracker = playingTracker()
        tracker.onIsPlayingChanged(false, 10_000)
        tracker.onIsPlayingChanged(true, 200_000)
        assertEquals(1, tracker.onTransition(Transition.FORWARD_SKIP, 205_000)?.skipsInRow)
    }

    @Test
    fun `completed tracks and jumps reset the streak`() {
        val tracker = playingTracker()
        tracker.onTransition(Transition.FORWARD_SKIP, 1_000)
        tracker.onTransition(Transition.FORWARD_SKIP, 2_000)
        assertEquals(0, tracker.onTransition(Transition.COMPLETED, 200_000)?.skipsInRow)
        tracker.onTransition(Transition.FORWARD_SKIP, 201_000)
        assertEquals(0, tracker.onTransition(Transition.JUMP, 202_000)?.skipsInRow)
    }

    @Test
    fun `repeats of the same track add up`() {
        val tracker = playingTracker()
        repeat(3) { tracker.onTransition(Transition.REPEAT, (it + 1) * 180_000L) }
        assertEquals(4, tracker.onTransition(Transition.REPEAT, 720_000)?.sameTrackRepeats)
        assertEquals(0, tracker.onTransition(Transition.COMPLETED, 900_000)?.sameTrackRepeats)
    }

    @Test
    fun `only a deliberate pause reports its length on resume`() {
        val tracker = playingTracker()
        assertNull(tracker.onPlayWhenReadyChanged(false, deliberate = true, nowMs = 10_000))
        assertEquals(240_000L, tracker.onPlayWhenReadyChanged(true, deliberate = true, nowMs = 250_000)?.pausedMs)
        tracker.onPlayWhenReadyChanged(false, deliberate = false, nowMs = 300_000)
        assertEquals(0L, tracker.onPlayWhenReadyChanged(true, deliberate = false, nowMs = 900_000)?.pausedMs)
    }

    @Test
    fun `a new queue clears the streak and the pending pause`() {
        val tracker = playingTracker()
        tracker.onTransition(Transition.FORWARD_SKIP, 1_000)
        tracker.onPlayWhenReadyChanged(false, deliberate = true, nowMs = 2_000)
        tracker.reset(3_000)
        val resumed = tracker.onPlayWhenReadyChanged(true, deliberate = true, nowMs = 600_000)
        assertEquals(0, resumed?.skipsInRow)
        assertEquals(0L, resumed?.pausedMs)
    }

    @Test
    fun `after an offer the tracker stays quiet, then starts from zero`() {
        val tracker = playingTracker()
        repeat(3) { tracker.onTransition(Transition.FORWARD_SKIP, (it + 1) * 1_000L) }
        tracker.markOffered(4_000)
        assertNull(tracker.onTransition(Transition.FORWARD_SKIP, 5_000))
        val later = 4_000 + ListeningStreakTracker.COOLDOWN_MS
        tracker.onTransition(Transition.COMPLETED, later)
        assertEquals(1, tracker.onTransition(Transition.FORWARD_SKIP, later + 1_000)?.skipsInRow)
    }

    @Test
    fun `artist key keeps the lead artist only`() {
        assertEquals("yoasobi", FreshMixSeedPicker.artistKey("YOASOBI feat. Ayase"))
        assertEquals("daft punk", FreshMixSeedPicker.artistKey(" Daft Punk & Pharrell"))
        assertEquals("ado", FreshMixSeedPicker.artistKey("Ado, Vaundy"))
    }

    @Test
    fun `choose skips recent artists, recent songs and streams`() {
        val songs = listOf(
            song(1, "Tired Artist"),
            song(2, "Fresh One"),
            song(3, "Fresh Two", source = SongSource.STREAM),
            song(4, "Fresh Three"),
        )
        val picked = (0 until 50).mapNotNull {
            FreshMixSeedPicker.choose(songs, setOf("tired artist"), setOf(4L), Random(it))
        }.map(Song::id).toSet()
        assertEquals(setOf(2L), picked)
    }

    @Test
    fun `choose returns null when nothing is fresh`() {
        assertNull(FreshMixSeedPicker.choose(listOf(song(1, "Same")), setOf("same"), emptySet()))
        assertNull(FreshMixSeedPicker.choose(emptyList(), emptySet(), emptySet()))
    }

    @Test
    fun `choose stays within the most loved shortlist`() {
        val songs = (1L..40L).map { song(it, "Artist $it") }
        val picked = (0 until 200).mapNotNull { FreshMixSeedPicker.choose(songs, emptySet(), emptySet(), Random(it)) }
        assertTrue(picked.all { it.id <= 12 })
    }

    private fun song(id: Long, artist: String, source: SongSource = SongSource.LOCAL) = Song(
        id = id,
        title = "Song $id",
        artist = artist,
        album = "",
        durationMs = 200_000,
        sourceUri = "content://media/$id",
        source = source,
    )
}

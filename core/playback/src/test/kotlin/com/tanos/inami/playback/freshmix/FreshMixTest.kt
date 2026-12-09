package com.tanos.inami.playback.freshmix

import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.playback.freshmix.ListeningStreakTracker.Transition
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FreshMixTest {

    private fun tracker(graceSkips: Int = ListeningStreakTracker.GRACE_SKIPS): ListeningStreakTracker =
        ListeningStreakTracker(graceSkips = graceSkips).apply { onIsPlayingChanged(true, 0L) }

    private fun ListeningStreakTracker.skip(nowMs: Long) = onTransition(Transition.FORWARD_SKIP, nowMs)

    @Test
    fun `the first three skips after a queue change are forgiven`() {
        val subject = tracker()
        assertEquals(0, subject.skip(5_000).skipsInWindow)
        assertEquals(0, subject.skip(9_000).skipsInWindow)
        assertEquals(0, subject.skip(12_000).skipsInWindow)
        assertEquals(1, subject.skip(16_000).skipsInWindow)
        assertEquals(2, subject.skip(20_000).skipsInWindow)
    }

    @Test
    fun `a rage run is reported even while the grace is active`() {
        val subject = tracker()
        val streak = (1..5).map { subject.skip(it * 1_500L) }.last()
        assertTrue(streak.rage)
        assertEquals(2, streak.skipsInWindow)
    }

    @Test
    fun `skips far apart fall out of the sliding window`() {
        val subject = tracker(graceSkips = 0)
        subject.skip(1_000)
        subject.skip(2_000)
        subject.onIsPlayingChanged(false, 3_000)
        subject.onIsPlayingChanged(true, 100_000)
        assertEquals(1, subject.skip(103_000).skipsInWindow)
    }

    @Test
    fun `listening past the early budget breaks the run`() {
        val subject = tracker(graceSkips = 0)
        subject.skip(5_000)
        subject.skip(10_000)
        assertEquals(0, subject.skip(70_000).skipsInWindow)
    }

    @Test
    fun `short tracks get a shorter early budget`() {
        val subject = tracker(graceSkips = 0)
        subject.onDurationChanged(20_000)
        assertEquals(0, subject.skip(5_000).skipsInWindow)
    }

    @Test
    fun `long tracks are capped at 20 seconds`() {
        val subject = tracker(graceSkips = 0)
        subject.onDurationChanged(600_000)
        assertEquals(1, subject.skip(15_000).skipsInWindow)
        subject.onDurationChanged(600_000)
        assertEquals(0, subject.skip(35_000).skipsInWindow)
    }

    @Test
    fun `an unresolved duration falls back to 15 seconds`() {
        val subject = tracker(graceSkips = 0)
        subject.onDurationChanged(-9_223_372_036_854_775_807L)
        assertEquals(1, subject.skip(14_000).skipsInWindow)
        subject.onDurationChanged(0)
        assertEquals(0, subject.skip(44_000).skipsInWindow)
    }

    @Test
    fun `paused time does not count as listening`() {
        val subject = tracker(graceSkips = 0)
        subject.onIsPlayingChanged(false, 10_000)
        subject.onIsPlayingChanged(true, 200_000)
        assertEquals(1, subject.skip(207_000).skipsInWindow)
    }

    @Test
    fun `completed tracks and jumps reset the run`() {
        val subject = tracker(graceSkips = 0)
        subject.skip(1_000)
        subject.skip(2_000)
        assertEquals(0, subject.onTransition(Transition.COMPLETED, 200_000).skipsInWindow)
        subject.skip(201_000)
        assertEquals(0, subject.onTransition(Transition.JUMP, 202_000).skipsInWindow)
    }

    @Test
    fun `repeats of the same track add up`() {
        val subject = tracker()
        repeat(3) { subject.onTransition(Transition.REPEAT, (it + 1) * 180_000L) }
        assertEquals(4, subject.onTransition(Transition.REPEAT, 720_000).sameTrackRepeats)
        assertEquals(0, subject.onTransition(Transition.COMPLETED, 900_000).sameTrackRepeats)
    }

    @Test
    fun `an internal queue move is neither counted nor charged to the grace`() {
        val subject = tracker()
        subject.suppressNextTransition()
        subject.onTransition(Transition.COMPLETED, 1_000)
        assertEquals(0, subject.skip(2_000).skipsInWindow)
        assertEquals(0, subject.skip(3_000).skipsInWindow)
        assertEquals(0, subject.skip(4_000).skipsInWindow)
        assertEquals(1, subject.skip(5_000).skipsInWindow)
    }

    @Test
    fun `after an offer the tracker stays quiet, then forgives a single skip`() {
        val subject = tracker(graceSkips = 0)
        repeat(3) { subject.skip((it + 1) * 1_000L) }
        assertTrue(subject.skip(4_000).canOffer)
        subject.markOffered(4_000)
        val duringCooldown = subject.skip(5_000)
        assertEquals(0, duringCooldown.skipsInWindow)
        assertFalse(duringCooldown.canOffer)
        val later = 4_000 + ListeningStreakTracker.COOLDOWN_MS
        subject.onTransition(Transition.COMPLETED, later)
        assertEquals(1, subject.skip(later + 1_000).skipsInWindow)
        assertEquals(2, subject.skip(later + 2_000).skipsInWindow)
        assertEquals(3, subject.skip(later + 3_000).skipsInWindow)
        assertTrue(subject.skip(later + 4_000).canOffer)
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
    fun `choose prefers the artist the user has been looping`() {
        val songs = listOf(
            song(1, "Looped Artist"),
            song(2, "Other Artist"),
            song(3, "Looped Artist"),
        )
        val picked = (0 until 20).mapNotNull {
            FreshMixSeedPicker.choose(
                candidates = songs,
                avoidArtists = setOf("looped artist", "other artist"),
                avoidSongIds = setOf(1L),
                random = Random(it),
                preferredArtist = "Looped Artist",
            )
        }.map(Song::id).toSet()
        assertEquals(setOf(3L), picked)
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

    private fun song(
        id: Long,
        artist: String,
        source: SongSource = SongSource.LOCAL,
    ) = Song(
        id = id,
        title = "Song $id",
        artist = artist,
        album = "",
        durationMs = 200_000,
        sourceUri = "content://media/$id",
        source = source,
    )
}

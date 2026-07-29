package com.tanos.inami.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class CrossfadeHandoffPolicyTest {

    @Test
    fun `buffering primary never triggers another seek`() {
        assertEquals(
            CrossfadeHandoffAction.WAIT,
            action(ready = false, playing = false, driftMs = 4_000, attempts = 1, elapsedMs = 2_000),
        )
    }

    @Test
    fun `tightly synchronized primary starts handoff ramp`() {
        assertEquals(
            CrossfadeHandoffAction.START_RAMP,
            action(ready = true, playing = true, driftMs = 30, attempts = 1, elapsedMs = 50),
        )
    }

    @Test
    fun `audible drift does not start handoff ramp`() {
        assertEquals(
            CrossfadeHandoffAction.WAIT,
            action(ready = true, playing = true, driftMs = 100, attempts = 1, elapsedMs = 50),
        )
    }

    @Test
    fun `large drift waits for initial exact seek to settle`() {
        assertEquals(
            CrossfadeHandoffAction.WAIT,
            action(ready = true, playing = true, driftMs = 4_000, attempts = 1, elapsedMs = 349),
        )
    }

    @Test
    fun `large settled drift allows one exact correction`() {
        assertEquals(
            CrossfadeHandoffAction.RETRY_EXACT_SEEK,
            action(ready = true, playing = true, driftMs = 4_000, attempts = 1, elapsedMs = 350),
        )
    }

    @Test
    fun `adjusted seek falls back instead of looping`() {
        assertEquals(
            CrossfadeHandoffAction.FALLBACK,
            action(ready = true, playing = true, driftMs = 4_000, attempts = 2, elapsedMs = 350),
        )
    }

    @Test
    fun `pause during fade promotes displayed target`() {
        assertEquals(
            CrossfadePauseAction.PROMOTE_TARGET,
            CrossfadePausePolicy.nextAction(playWhenReady = false, fading = true, handoff = false),
        )
    }

    @Test
    fun `pause during handoff completes on current target`() {
        assertEquals(
            CrossfadePauseAction.COMPLETE_HANDOFF,
            CrossfadePausePolicy.nextAction(playWhenReady = false, fading = true, handoff = true),
        )
    }

    @Test
    fun `playing state leaves crossfade untouched`() {
        assertEquals(
            CrossfadePauseAction.NONE,
            CrossfadePausePolicy.nextAction(playWhenReady = true, fading = true, handoff = false),
        )
    }

    private fun action(
        ready: Boolean,
        playing: Boolean,
        driftMs: Long,
        attempts: Int,
        elapsedMs: Long,
    ): CrossfadeHandoffAction = CrossfadeHandoffPolicy.nextAction(
        primaryReady = ready,
        primaryPlaying = playing,
        driftMs = driftMs,
        seekAttempts = attempts,
        millisSinceLastSeek = elapsedMs,
    )
}

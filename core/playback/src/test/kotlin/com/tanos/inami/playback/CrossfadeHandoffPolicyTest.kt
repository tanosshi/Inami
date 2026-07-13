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
    fun `synchronized primary starts handoff ramp`() {
        assertEquals(
            CrossfadeHandoffAction.START_RAMP,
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

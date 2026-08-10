package com.tanos.inami.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class CrossfadeHandoffPolicyTest {
    @Test
    fun `buffering primary remains muted`() {
        assertEquals(
            CrossfadeHandoffAction.WAIT,
            action(ready = false, playing = false, advancing = false, driftMs = 4_000),
        )
    }

    @Test
    fun `ready primary must advance before ramp`() {
        assertEquals(
            CrossfadeHandoffAction.WAIT,
            action(ready = true, playing = true, advancing = false, driftMs = 0, stableTicks = 3),
        )
    }

    @Test
    fun `one aligned sample does not start normal ramp`() {
        assertEquals(
            CrossfadeHandoffAction.WAIT,
            action(ready = true, playing = true, advancing = true, driftMs = 4, stableTicks = 2),
        )
    }

    @Test
    fun `three tightly aligned samples start normal ramp`() {
        assertEquals(
            CrossfadeHandoffAction.START_RAMP,
            action(ready = true, playing = true, advancing = true, driftMs = 10, stableTicks = 3),
        )
    }

    @Test
    fun `drift above ten milliseconds does not start normal ramp`() {
        assertEquals(
            CrossfadeHandoffAction.WAIT,
            action(
                ready = true,
                playing = true,
                advancing = true,
                driftMs = 11,
                stableTicks = 0,
                elapsedMs = 149,
            ),
        )
    }

    @Test
    fun `settled drift allows one exact correction`() {
        assertEquals(
            CrossfadeHandoffAction.RETRY_EXACT_SEEK,
            action(
                ready = true,
                playing = true,
                advancing = true,
                driftMs = 100,
                attempts = 1,
                elapsedMs = 150,
            ),
        )
    }

    @Test
    fun `exhausted seeks use safe ramp only when primary advances`() {
        assertEquals(
            CrossfadeHandoffAction.START_SAFE_RAMP,
            action(
                ready = true,
                playing = true,
                advancing = true,
                driftMs = 100,
                attempts = 2,
            ),
        )
        assertEquals(
            CrossfadeHandoffAction.WAIT,
            action(
                ready = true,
                playing = true,
                advancing = false,
                driftMs = 100,
                attempts = 2,
            ),
        )
    }

    @Test
    fun `timeout uses safe ramp instead of hard completion`() {
        assertEquals(
            CrossfadeHandoffAction.START_SAFE_RAMP,
            action(
                ready = true,
                playing = true,
                advancing = true,
                driftMs = 100,
                timedOut = true,
            ),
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

    @Test
    fun `delayed cleanup rejects a reused secondary generation`() {
        assertEquals(
            false,
            CrossfadeCleanupPolicy.canRun(
                scheduledGeneration = 4,
                currentGeneration = 5,
                fading = false,
                handoff = false,
                secondaryPrimed = false,
            ),
        )
    }

    @Test
    fun `delayed cleanup runs only for an idle matching generation`() {
        assertEquals(
            true,
            CrossfadeCleanupPolicy.canRun(
                scheduledGeneration = 5,
                currentGeneration = 5,
                fading = false,
                handoff = false,
                secondaryPrimed = false,
            ),
        )
    }

    private fun action(
        ready: Boolean,
        playing: Boolean,
        advancing: Boolean,
        driftMs: Long,
        stableTicks: Int = 0,
        attempts: Int = 1,
        elapsedMs: Long = 0,
        timedOut: Boolean = false,
    ): CrossfadeHandoffAction = CrossfadeHandoffPolicy.nextAction(
        primaryReady = ready,
        primaryPlaying = playing,
        primaryAdvancing = advancing,
        driftMs = driftMs,
        stableTicks = stableTicks,
        seekAttempts = attempts,
        millisSinceLastSeek = elapsedMs,
        timedOut = timedOut,
    )
}

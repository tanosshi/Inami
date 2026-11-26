package com.tanos.inami.designsystem.component

import androidx.compose.animation.core.snap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import com.tanos.inami.designsystem.InamiHapticFeedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PullSearchStateTest {

    private class RecordingHaptic : InamiHapticFeedback {
        override var enabled: Boolean = true
        var tensionCalls = 0
        var armCalls = 0
        var releaseCalls = 0
        override fun pullRefreshTension(depth: Float) {
            tensionCalls++
        }

        override fun microDialPrecision() {
            armCalls++
        }

        override fun pullRefreshRelease() {
            releaseCalls++
        }
    }

    private val haptic = RecordingHaptic()
    private var opened = 0

    private fun state(gate: () -> Boolean = { true }): PullSearchState = PullSearchState(
        slowPullPx = 1200f,
        flingPullPx = 240f,
        flingVelocityPx = 4000f,
        haptic = haptic,
        settleSpec = snap(),
        scope = CoroutineScope(Dispatchers.Unconfined),
        gate = gate,
        onOpenSearch = { opened++ },
    )

    private fun PullSearchState.pull(dy: Float) {
        onPostScroll(Offset.Zero, Offset(0f, dy), NestedScrollSource.UserInput)
    }

    private fun PullSearchState.release(velocity: Float) {
        runBlocking { onPreFling(Velocity(0f, velocity)) }
    }

    private fun clear() {
        opened = 0
        haptic.tensionCalls = 0
        haptic.armCalls = 0
        haptic.releaseCalls = 0
    }

    @Test
    fun slowPullPastDistanceOpensOnRelease() {
        val state = state()
        repeat(13) { state.pull(100f) }
        assertTrue(state.progress > 0f)
        state.release(0f)
        assertEquals(1, opened)
        assertEquals(1, haptic.releaseCalls)
    }

    @Test
    fun hardFlingFromShortPullOpensOnRelease() {
        val state = state()
        repeat(3) { state.pull(100f) }
        state.release(5000f)
        assertEquals(1, opened)
    }

    @Test
    fun shortPullWithoutVelocityDoesNothing() {
        clear()
        val state = state()
        repeat(2) { state.pull(100f) }
        state.release(0f)
        assertEquals(0, opened)
        assertEquals(0, haptic.releaseCalls)
    }

    @Test
    fun gatedStateIgnoresPullsAndFling() {
        clear()
        val state = state(gate = { false })
        repeat(13) { state.pull(100f) }
        assertEquals(0f, state.progress)
        state.release(9000f)
        assertEquals(0, opened)
        assertEquals(0, haptic.tensionCalls)
    }

    @Test
    fun armTickFiresOncePerRisingEdge() {
        clear()
        val state = state()
        state.pull(700f)
        assertEquals(1, haptic.armCalls)
        state.pull(10f)
        assertEquals(1, haptic.armCalls)
        state.pull(-320f)
        state.pull(320f)
        assertEquals(2, haptic.armCalls)
    }

    @Test
    fun progressIsQuantizedToTwentieths() {
        val state = state()
        state.pull(600f)
        assertEquals(0.5f, state.progress)
        state.pull(50f)
        assertEquals(0.55f, state.progress)
    }

    @Test
    fun pullingBackReducesProgress() {
        val state = state()
        state.pull(600f)
        state.pull(-200f)
        assertEquals(0.35f, state.progress)
        assertFalse(state.armed)
    }

    @Test
    fun overshootClampsAtFullProgress() {
        val state = state()
        state.pull(5000f)
        assertEquals(1f, state.progress)
    }

    @Test
    fun tensionFiresPerDepthStepNotPerFrame() {
        clear()
        val state = state()
        repeat(4) { state.pull(5f) }
        assertEquals(0, haptic.tensionCalls)
        state.pull(120f)
        assertEquals(1, haptic.tensionCalls)
    }

    @Test
    fun nonUserInputSourcesAreIgnored() {
        clear()
        val state = state()
        state.onPostScroll(Offset.Zero, Offset(0f, 5000f), NestedScrollSource.SideEffect)
        assertEquals(0f, state.progress)
    }
}

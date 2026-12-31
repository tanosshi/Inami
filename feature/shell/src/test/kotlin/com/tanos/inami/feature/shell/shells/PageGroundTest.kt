package com.tanos.inami.feature.shell.shells

import androidx.compose.animation.core.spring
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageGroundTest {
    private val clock = BroadcastFrameClock()
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
    private val strength = mutableFloatStateOf(1f)

    private fun ground(page: Int, offset: Float = 0f, homeIndex: Int = 0) =
        PageGround(PagerState(page, offset) { 5 }, scope, strength).apply {
            this.homeIndex = homeIndex
            plain = Color.White
            home = Color.Black
        }

    @After
    fun stop() = scope.cancel()

    @Test
    fun `the colour follows the finger across the halfway point`() {
        val swipe = listOf(ground(0), ground(0, 0.25f), ground(0, 0.49f), ground(1, -0.49f), ground(1, -0.25f), ground(1)).map { it.colour().red }
        assertEquals(0f, swipe.first(), 0.01f)
        assertEquals(1f, swipe.last(), 0.01f)
        swipe.zipWithNext { before, after -> assertTrue("$swipe", after > before) }
        assertEquals("$swipe", swipe[2], swipe[3], 0.05f)
    }

    @Test
    fun `only the pages next to Home are touched by its colour`() {
        assertEquals(Color.White, ground(3, -0.4f).colour())
        assertEquals(Color.White, ground(0, homeIndex = -1).colour())
        assertEquals(homeShareAt(1.7f, 2), homeShareAt(2.3f, 2), 0.001f)
    }

    @Test
    fun `other styles keep the plain colour`() {
        strength.floatValue = 0f
        assertEquals(Color.White, ground(0).colour())
    }

    @Test
    fun `a jump starts from the old colour and ends on the new one`() {
        val ground = ground(0)
        ground.easeJump(spring(stiffness = 1600f))
        // Stands in for the pager landing three pages away within one frame.
        ground.homeIndex = 3
        assertEquals(0f, ground.colour().red, 0.01f)
        val frames = (0L..60L).map { frame ->
            clock.sendFrame(frame * 16_000_000L)
            ground.colour().red
        }
        frames.zipWithNext { before, after -> assertTrue("$frames", after >= before - 0.001f) }
        assertTrue("$frames", frames.any { it in 0.1f..0.9f })
        assertEquals(1f, frames.last(), 0.01f)
    }

    @Test
    fun `a second jump goes on from the colour on screen`() {
        val ground = ground(0)
        ground.easeJump(spring(stiffness = 1600f))
        ground.homeIndex = 3
        repeat(4) { clock.sendFrame(it * 16_000_000L) }
        val shown = ground.colour().red
        assertTrue("$shown", shown in 0.05f..0.95f)
        ground.easeJump(spring(stiffness = 1600f))
        ground.homeIndex = 0
        assertEquals(shown, ground.colour().red, 0.02f)
    }
}

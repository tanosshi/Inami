package com.tanos.inami.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PauseFadeTest {
    private var pending: Runnable? = null
    private val volumes = mutableListOf<Float>()
    private val ramp = VolumeRamp(
        schedule = { step, _ -> pending = step },
        unschedule = { pending = null },
        apply = { volumes += it },
    )

    private fun runSteps(count: Int = Int.MAX_VALUE) {
        var left = count
        while (left-- > 0) (pending ?: return).also { pending = null }.run()
    }

    @Test
    fun `fades down evenly and only then finishes`() {
        var paused = false
        ramp.rampTo(0f) { paused = true }
        assertFalse(paused)
        runSteps()
        assertTrue(paused)
        assertEquals(0f, volumes.last(), 0f)
        assertEquals(volumes.sortedDescending(), volumes)
        assertTrue(volumes.size in 24..27)
    }

    @Test
    fun `playing again halfway goes on from where the volume is`() {
        var paused = false
        ramp.rampTo(0f) { paused = true }
        runSteps(10)
        val halfway = volumes.last()
        volumes.clear()
        ramp.rampTo(1f)
        runSteps()
        assertFalse(paused)
        assertTrue(volumes.first() > halfway)
        assertEquals(1f, volumes.last(), 0f)
    }

    @Test
    fun `a request is used once and does not last`() {
        var time = 1_000L
        val fade = PauseFade { time }
        fade.request()
        assertFalse("switched off", fade.take())
        fade.enabled = true
        fade.request()
        assertTrue(fade.take())
        assertFalse(fade.take())
        fade.request()
        time += 2_000
        assertFalse(fade.take())
    }
}

package com.tanos.inami.provider.youtube.data.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResolveLaneHealthTest {
    private var now = 0L
    private val health = ResolveLaneHealth(
        failureThreshold = 3,
        openDurationMs = 60_000L,
        demotedForMs = 10_000L,
        now = { now },
    )
    private val youTube = listOf(ResolveLane.DIRECT, ResolveLane.NEWPIPE)

    @Test
    fun `untried lanes start in preference order, each after the one before had its usual time`() {
        val schedule = health.schedule(youTube)

        assertEquals(listOf(ResolveLane.DIRECT, ResolveLane.NEWPIPE), schedule.map { it.key })
        assertEquals(0L, schedule[0].startAfterMs)
        assertEquals((ResolveLane.DIRECT.typicalLatencyMs * 1.5).toLong(), schedule[1].startAfterMs)
    }

    @Test
    fun `measured latency moves the hedge`() {
        repeat(20) { health.recordSuccess(ResolveLane.DIRECT, latencyMs = 200L) }

        val newPipeStart = health.schedule(youTube)[1].startAfterMs

        assertTrue("fast lead should hedge sooner, was $newPipeStart", newPipeStart in 300L..400L)
    }

    @Test
    fun `a lane that just failed moves behind the healthy one, then gets its turn back`() {
        health.recordFailure(ResolveLane.DIRECT)

        assertEquals(listOf(ResolveLane.NEWPIPE, ResolveLane.DIRECT), health.schedule(youTube).map { it.key })

        now += 10_001L
        assertEquals(listOf(ResolveLane.DIRECT, ResolveLane.NEWPIPE), health.schedule(youTube).map { it.key })
    }

    @Test
    fun `a lane that keeps failing is skipped until its circuit closes`() {
        repeat(3) { health.recordFailure(ResolveLane.DIRECT) }

        assertEquals(listOf(ResolveLane.NEWPIPE), health.schedule(youTube).map { it.key })

        now += 60_001L
        assertTrue(ResolveLane.DIRECT in health.schedule(youTube).map { it.key })
    }

    @Test
    fun `with every circuit open each lane still gets a trial`() {
        youTube.forEach { lane -> repeat(3) { health.recordFailure(lane) } }

        assertEquals(youTube.toSet(), health.schedule(youTube).map { it.key }.toSet())
    }

    @Test
    fun `a success clears the failures`() {
        repeat(2) { health.recordFailure(ResolveLane.DIRECT) }
        health.recordSuccess(ResolveLane.DIRECT, latencyMs = 400L)
        health.recordFailure(ResolveLane.DIRECT)

        assertTrue(!health.isOpen(ResolveLane.DIRECT))
    }

    @Test
    fun `the schedule end follows the last lane`() {
        val schedule = health.schedule(youTube)

        assertEquals(
            schedule[1].startAfterMs + (ResolveLane.NEWPIPE.typicalLatencyMs * 1.5).toLong(),
            health.scheduleEndMs(schedule),
        )
    }
}

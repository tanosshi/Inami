package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.data.SourceHealthGate
import com.tanos.inami.model.SourceHealthStatus
import com.tanos.inami.model.SourceOutcome
import com.tanos.inami.model.StreamFallbackSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamFallbackGateTest {

    private class FakeHealth(vararg statuses: Pair<String, SourceHealthStatus>) : SourceHealthGate {
        private val bySource = statuses.toMap()
        val races = mutableListOf<Map<String, SourceOutcome>>()

        override fun status(area: String, source: String) = bySource[source] ?: SourceHealthStatus.HEALTHY

        override fun reportRace(area: String, outcomes: Map<String, SourceOutcome>) {
            assertEquals(StreamFallbackSource.AREA, area)
            races += outcomes
        }
    }

    private val invidious = StreamFallbackSource.INVIDIOUS
    private val soundCloud = StreamFallbackSource.SOUNDCLOUD

    @Test
    fun `an off fallback is dropped unless every fallback is off`() {
        val oneOff = StreamFallbackGate(FakeHealth(invidious to SourceHealthStatus.OFF), pause = {})
        assertEquals(listOf(soundCloud), oneOff.running(listOf(invidious, soundCloud)))
        assertTrue(oneOff.isOff(invidious))

        val allOff = StreamFallbackGate(
            FakeHealth(invidious to SourceHealthStatus.OFF, soundCloud to SourceHealthStatus.OFF),
            pause = {},
        )
        assertEquals(listOf(invidious, soundCloud), allOff.running(listOf(invidious, soundCloud)))
    }

    @Test
    fun `a slowed fallback waits a second and starts behind the others`() = runTest {
        val waits = mutableListOf<Long>()
        val gate = StreamFallbackGate(FakeHealth(soundCloud to SourceHealthStatus.SLOWED)) { waits += it }
        assertEquals(1_000L, gate.headStartMs(soundCloud))
        assertEquals(listOf(invidious, soundCloud), gate.order(listOf(soundCloud, invidious)))
        assertEquals(0L, gate.headStartMs(invidious))

        gate.stage(invidious, StreamFallbackGate.newOutcomes()) { "played" }
        assertTrue(waits.isEmpty())

        gate.stage(soundCloud, StreamFallbackGate.newOutcomes()) { "played" }
        assertEquals(listOf(1_000L), waits)
    }

    @Test
    fun `a stage records a play or a real failure and ignores a song it cannot match`() = runTest {
        val health = FakeHealth()
        val gate = StreamFallbackGate(health, pause = {})
        val outcomes = StreamFallbackGate.newOutcomes()

        gate.stage(invidious, outcomes) { "played" }
        gate.stage(soundCloud, outcomes) { null }
        try {
            gate.stage(StreamFallbackSource.YOUTUBE, outcomes) { error("refused") }
        } catch (_: IllegalStateException) {
        }
        gate.report(outcomes)

        assertEquals(
            mapOf(invidious to SourceOutcome.USEFUL, StreamFallbackSource.YOUTUBE to SourceOutcome.FAILED),
            health.races.single(),
        )
    }

    @Test
    fun `an inconclusive failure and a lost race are not judged`() = runTest {
        val health = FakeHealth()
        val gate = StreamFallbackGate(health, pause = {})
        val outcomes = StreamFallbackGate.newOutcomes()

        try {
            gate.stage(invidious, outcomes, conclusive = { false }) { error("video unavailable") }
        } catch (_: IllegalStateException) {
        }
        try {
            gate.stage(soundCloud, outcomes) { throw CancellationException("lost the race") }
        } catch (_: CancellationException) {
        }
        gate.report(outcomes)

        assertTrue(health.races.isEmpty())
    }

    @Test
    fun `a result stage records by success`() = runTest {
        val health = FakeHealth()
        val gate = StreamFallbackGate(health, pause = {})
        val outcomes = StreamFallbackGate.newOutcomes()

        gate.attempt(StreamFallbackSource.YT_DLP, outcomes) { Result.success("played") }
        gate.report(outcomes)

        assertEquals(mapOf(StreamFallbackSource.YT_DLP to SourceOutcome.USEFUL), health.races.single())
    }
}

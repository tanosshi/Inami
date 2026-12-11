package com.tanos.inami.data.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

class TempoTrackerTest {

    private fun groove(
        bpm: Double,
        sampleRate: Int,
        seconds: Double,
        shiftSeconds: Double = 0.0,
        seed: Int = 1,
        noise: Double = 0.05,
        halfTime: Boolean = false,
    ): TempoTracker.Envelope {
        val random = Random(seed)
        val total = (seconds * sampleRate).toInt()
        val beat = 60.0 / bpm
        val pcm = ShortArray(total * 2)
        for (index in 0 until total) {
            val time = index.toDouble() / sampleRate + shiftSeconds
            val position = time / beat
            val beatNumber = floor(position).toLong()
            val sinceBeat = (position - beatNumber) * beat
            val eighth = position * 2
            val sinceEighth = (eighth - floor(eighth)) * beat / 2
            var value = 0.5 * exp(-sinceBeat * 30) * sin(2 * PI * 55 * sinceBeat)
            val snare = if (halfTime) beatNumber % 4 == 2L else beatNumber % 2 == 1L
            if (snare) value += 0.35 * exp(-sinceBeat * 18) * (random.nextDouble() * 2 - 1)
            value += 0.08 * exp(-sinceEighth * 60) * (random.nextDouble() * 2 - 1)
            value += 0.2 * sin(2 * PI * 82.4 * time)
            value += noise * (random.nextDouble() * 2 - 1)
            val sample = (value.coerceIn(-1.0, 1.0) * 32_000).toInt().toShort()
            pcm[index * 2] = sample
            pcm[index * 2 + 1] = sample
        }
        return TempoTracker.Envelope(sampleRate).apply { accept(pcm, pcm.size, 2) }
    }

    @Test
    fun `finds the tempo of a groove at common sample rates`() {
        for (sampleRate in listOf(24_000, 44_100, 48_000)) {
            for (bpm in listOf(87.0, 104.0, 128.0, 140.0)) {
                val tempo = TempoTracker.estimate(listOf(groove(bpm, sampleRate, 24.0)))
                assertEquals("bpm $bpm at $sampleRate", bpm, tempo.bpm.toDouble(), 0.75)
                assertTrue("confidence at $bpm", tempo.confidence > 0.2f)
            }
        }
    }

    @Test
    fun `octave-ambiguous grooves land on one octave at every sample rate`() {
        for ((bpm, halfTime) in listOf(172.0 to false, 70.0 to true)) {
            val readings = listOf(24_000, 44_100, 48_000).map { sampleRate ->
                TempoTracker.estimate(listOf(groove(bpm, sampleRate, 24.0, halfTime = halfTime))).bpm.toDouble()
            }
            assertTrue("readings $readings", readings.max() - readings.min() < 1.0)
            val octave = listOf(bpm, bpm * 2, bpm / 2).minBy { kotlin.math.abs(it - readings.first()) }
            assertEquals("readings $readings", octave, readings.first(), 0.75)
        }
    }

    @Test
    fun `a shift of a few milliseconds never changes the tempo`() {
        for (bpm in listOf(93.0, 123.0, 150.0)) {
            val readings = listOf(0.0, 0.004, 0.012, 0.026, 0.051).map { shift ->
                TempoTracker.estimate(listOf(groove(bpm, 44_100, 24.0, shift))).bpm
            }
            assertTrue("readings $readings", readings.max() - readings.min() < 0.6f)
            assertEquals(bpm, readings.average(), 0.75)
        }
    }

    @Test
    fun `beat phase lands on the kick`() {
        for (shift in listOf(0.0, 0.11, 0.237)) {
            val bpm = 120.0
            val envelope = groove(bpm, 44_100, 24.0, shiftSeconds = shift)
            val tempo = TempoTracker.estimate(listOf(envelope))
            val beat = 60.0 / bpm
            val expected = ((beat - shift % beat) % beat)
            val phase = TempoTracker.beatPhaseSeconds(envelope, tempo.bpm).toDouble()
            val error = kotlin.math.abs(phase - expected).let { minOf(it, beat - it) }
            assertTrue("shift $shift phase $phase expected $expected", error < 0.02)
        }
    }

    @Test
    fun `agreeing slices outvote one odd slice`() {
        val sampleRate = 48_000
        val agreeing = listOf(
            groove(120.0, sampleRate, 24.0, seed = 1, noise = 0.6),
            groove(120.0, sampleRate, 24.0, shiftSeconds = 3.0, seed = 2, noise = 0.6),
        )
        val tempo = TempoTracker.estimate(agreeing + groove(97.0, sampleRate, 24.0, seed = 3, noise = 0.6))
        assertEquals(120.0, tempo.bpm.toDouble(), 0.75)
        assertTrue("disagreement lowers confidence", tempo.confidence < TempoTracker.estimate(agreeing).confidence)
    }

    @Test
    fun `silence and steady noise carry no confident tempo`() {
        val sampleRate = 44_100
        val silence = TempoTracker.Envelope(sampleRate).apply { accept(ShortArray(24 * sampleRate * 2), 24 * sampleRate * 2, 2) }
        assertEquals(0f, TempoTracker.estimate(listOf(silence)).bpm)
        val random = Random(9)
        val noisePcm = ShortArray(24 * sampleRate * 2) { (random.nextInt(-3_000, 3_000)).toShort() }
        val noise = TempoTracker.Envelope(sampleRate).apply { accept(noisePcm, noisePcm.size, 2) }
        assertTrue(TempoTracker.estimate(listOf(noise)).confidence < 0.15f)
    }

    @Test
    fun `a slice shorter than a few seconds is left out`() {
        val short = groove(120.0, 44_100, 2.0)
        assertEquals(TempoConsensus(0f, 0f), TempoTracker.estimate(listOf(short)))
        assertEquals(120f, TempoTracker.estimate(listOf(short, groove(120.0, 44_100, 24.0))).bpm, 0.75f)
    }
}

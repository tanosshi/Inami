package com.tanos.inami.data.analysis

import org.junit.Assert.assertEquals
import org.junit.Test

class TempoConsensusTest {
    private fun slice(bpm: Float, confidence: Float) = SliceTempo(bpm, confidence)

    @Test
    fun `keeps a corroborated fast octave`() {
        val result = consensusTempo(listOf(slice(179f, 0.85f), slice(179f, 0.51f), slice(120.2f, 0.92f)))

        assertEquals(179f, result.bpm, 1f)
        assertEquals(0.41f, result.confidence, 0.02f)
    }

    @Test
    fun `keeps the fast octave when one in-range slice joins its cluster`() {
        val result = consensusTempo(listOf(slice(179f, 0.8f), slice(179f, 0.7f), slice(89.5f, 0.2f)))

        assertEquals(179f, result.bpm, 1f)
        assertEquals(0.57f, result.confidence, 0.02f)
    }

    @Test
    fun `keeps a double-time octave when one in-range slice joins its cluster`() {
        val result = consensusTempo(listOf(slice(220f, 0.8f), slice(220f, 0.7f), slice(110f, 0.2f)))

        assertEquals(220f, result.bpm, 1f)
        assertEquals(0.57f, result.confidence, 0.02f)
    }

    @Test
    fun `lets a confident in-range slice keep the folded octave`() {
        val result = consensusTempo(listOf(slice(179f, 0.1f), slice(179f, 0.1f), slice(89.5f, 1f)))

        assertEquals(89.5f, result.bpm, 0.5f)
    }

    @Test
    fun `folds a corroborated half-time octave`() {
        val result = consensusTempo(listOf(slice(65f, 0.68f), slice(65f, 0.64f), slice(129.6f, 0.54f)))

        assertEquals(130f, result.bpm, 1f)
        assertEquals(0.62f, result.confidence, 0.02f)
    }

    @Test
    fun `doubles a consistent half-time reading`() {
        val result = consensusTempo(listOf(slice(70f, 0.6f), slice(70f, 0.6f), slice(70f, 0.6f)))

        assertEquals(140f, result.bpm, 1f)
    }

    @Test
    fun `keeps the most confident slice when the other octave is not corroborated`() {
        val result = consensusTempo(listOf(slice(84.8f, 0.69f), slice(84.8f, 0.43f), slice(113f, 1f)))

        assertEquals(113f, result.bpm, 1f)
        assertEquals(0.47f, result.confidence, 0.02f)
    }

    @Test
    fun `keeps a consistent tempo above the fold range`() {
        val result = consensusTempo(listOf(slice(166.5f, 0.16f), slice(166.5f, 0.15f), slice(166.5f, 0.16f)))

        assertEquals(166.5f, result.bpm, 1f)
        assertEquals(0.16f, result.confidence, 0.02f)
    }

    @Test
    fun `keeps a consistent double-time tempo`() {
        val result = consensusTempo(listOf(slice(198.8f, 0.53f), slice(198.8f, 0.67f), slice(132.8f, 0.76f)))

        assertEquals(198.8f, result.bpm, 1f)
        assertEquals(0.37f, result.confidence, 0.02f)
    }

    @Test
    fun `keeps an in-range tempo on one scale`() {
        val result = consensusTempo(listOf(slice(129f, 0.39f), slice(129.4f, 0.27f), slice(129.1f, 0.19f)))

        assertEquals(129.1f, result.bpm, 0.5f)
        assertEquals(0.28f, result.confidence, 0.02f)
    }

    @Test
    fun `keeps a tempo near the fold boundary on one scale`() {
        val result = consensusTempo(listOf(slice(149.9f, 0.5f), slice(150.1f, 0.5f), slice(150.1f, 0.5f)))

        assertEquals(150.1f, result.bpm, 0.2f)
        assertEquals(0.33f, result.confidence, 0.02f)
    }

    @Test
    fun `keeps the fast octave in the selected cluster without a corroboration override`() {
        val result = consensusTempo(listOf(slice(179f, 1f), slice(179f, 0.1f), slice(120f, 0.9f)))

        assertEquals(179f, result.bpm, 1f)
        assertEquals(0.55f, result.confidence, 0.02f)
    }

    @Test
    fun `keeps a fast selected cluster near the fold boundary`() {
        val result = consensusTempo(listOf(slice(150.1f, 1f), slice(150.1f, 0.1f), slice(120f, 0.9f)))

        assertEquals(150.1f, result.bpm, 0.2f)
    }

    @Test
    fun `zero confidence yields zero`() {
        val result = consensusTempo(listOf(slice(179f, 0f), slice(179f, 0f), slice(120f, 0f)))

        assertEquals(0f, result.bpm, 0f)
        assertEquals(0f, result.confidence, 0f)
    }

    @Test
    fun `does not let two low-confidence slices outvote a strong one`() {
        val result = consensusTempo(listOf(slice(80f, 0.1f), slice(120f, 0.9f), slice(80f, 0.1f)))

        assertEquals(120f, result.bpm, 1f)
    }

    @Test
    fun `no usable slices yields zero`() {
        assertEquals(0f, consensusTempo(emptyList()).bpm, 0f)
    }
}

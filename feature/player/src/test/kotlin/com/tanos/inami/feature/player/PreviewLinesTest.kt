package com.tanos.inami.feature.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PreviewLinesTest {
    @Test
    fun `lines stay in the order they are sung and skip repeats and long ones`() {
        val lines = listOf("same words", "same words", "x".repeat(80), "first of three", " ", "second of three", "third of three")
        assertEquals(PreviewLines("first of three", "second of three", "third of three"), previewLines(lines))
    }

    @Test
    fun `a song without a good run still shows its own words`() {
        assertEquals(PreviewLines("la", "la", "la"), previewLines(listOf("la", "la", "la")))
    }

    @Test
    fun `too few lines give nothing`() {
        assertNull(previewLines(listOf("only one", "", "and another")))
    }
}

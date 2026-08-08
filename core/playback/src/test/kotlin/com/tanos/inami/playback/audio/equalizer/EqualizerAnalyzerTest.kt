package com.tanos.inami.playback.audio.equalizer

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerAnalyzerTest {
    @Test
    fun radix2FftFindsKnownSineBin() {
        val size = 1_024
        val expectedBin = 32
        val real = DoubleArray(size) { index -> sin(2.0 * PI * expectedBin * index / size) }
        val imaginary = DoubleArray(size)

        Radix2Fft.transform(real, imaginary)

        val peakBin = (1 until size / 2).maxBy { bin -> hypot(real[bin], imaginary[bin]) }
        assertEquals(expectedBin, peakBin)
        assertTrue(hypot(real[peakBin], imaginary[peakBin]) > size * 0.49)
    }
}

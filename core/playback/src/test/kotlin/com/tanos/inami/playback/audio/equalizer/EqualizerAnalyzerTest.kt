package com.tanos.inami.playback.audio.equalizer

import com.tanos.inami.model.SpectrumPosition
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerAnalyzerTest {
    @Test
    fun analyzerCapturesOnlyWhileVisibleOrVolumeMatching() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val analyzer = EqualizerAnalyzer(scope)
        analyzer.configure(enabled = true, position = SpectrumPosition.POST_EQ)

        assertFalse(analyzer.shouldCapture)
        analyzer.setVisible(true)
        assertTrue(analyzer.shouldCapture)
        analyzer.setVisible(false)
        assertFalse(analyzer.shouldCapture)
        analyzer.setAudition(active = true, volumeMatch = true)
        assertTrue(analyzer.shouldCapture)

        scope.cancel()
    }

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

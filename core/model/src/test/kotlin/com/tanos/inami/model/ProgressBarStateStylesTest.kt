package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ProgressBarStateStylesTest {

    @Test
    fun `default style applies during normal playback`() {
        val styles = ProgressBarStateStyles(
            draggingEnabled = true,
            draggingStyle = ProgressBarStyle.WAVEFORM,
        )

        assertEquals(
            ProgressBarStyle.CAPSULE,
            styles.resolve(
                defaultStyle = ProgressBarStyle.CAPSULE,
                isDragging = false,
                isPlaying = true,
            ),
        )
    }

    @Test
    fun `disabled custom states fall back to default style`() {
        val styles = ProgressBarStateStyles(
            draggingStyle = ProgressBarStyle.WAVEFORM,
            pausedStyle = ProgressBarStyle.FLAT,
        )

        assertEquals(
            ProgressBarStyle.CAPSULE,
            styles.resolve(
                defaultStyle = ProgressBarStyle.CAPSULE,
                isDragging = true,
                isPlaying = false,
            ),
        )
    }

    @Test
    fun `paused custom style applies when playback is not playing`() {
        val styles = ProgressBarStateStyles(
            pausedEnabled = true,
            pausedStyle = ProgressBarStyle.SEGMENTED,
        )

        assertEquals(
            ProgressBarStyle.SEGMENTED,
            styles.resolve(
                defaultStyle = ProgressBarStyle.ROUNDED,
                isDragging = false,
                isPlaying = false,
            ),
        )
    }

    @Test
    fun `dragging custom style takes precedence over paused style`() {
        val styles = ProgressBarStateStyles(
            draggingEnabled = true,
            draggingStyle = ProgressBarStyle.WAVEFORM,
            pausedEnabled = true,
            pausedStyle = ProgressBarStyle.FLAT,
        )

        assertEquals(
            ProgressBarStyle.WAVEFORM,
            styles.resolve(
                defaultStyle = ProgressBarStyle.CAPSULE,
                isDragging = true,
                isPlaying = false,
            ),
        )
    }
}

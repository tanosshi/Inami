package com.tanos.inami.data.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioIndexWindowsTest {
    @Test
    fun everyWindowStaysInsideTheSong() {
        val durations = listOf(2_000L, 5_500L, 61_000L, 240_000L, 8L * 60 * 60 * 1000)
        val spans = listOf(1_000L, 6_000L, 24_000L)
        durations.forEach { duration ->
            spans.forEach { span ->
                val fractions = (0 until 16).map { (it + 0.5) / 16.0 } + listOf(0.0, 0.12, 0.5, 0.72, 1.0)
                fractions.forEach { fraction ->
                    listOf(
                        AudioIndexWindows.anchored(duration, fraction, span),
                        AudioIndexWindows.centered(duration, fraction, span),
                    ).forEach { window ->
                        assertTrue(
                            "start ${window.startMs} of $duration at $fraction span $span",
                            window.startMs >= 0L,
                        )
                        assertTrue(
                            "end ${window.endMs} of $duration at $fraction span $span",
                            window.endMs <= duration,
                        )
                        assertEquals(
                            "span of $duration at $fraction",
                            span.coerceAtMost(duration),
                            window.spanMs,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun aWindowIsCentredWhereTheSongAllowsIt() {
        val window = AudioIndexWindows.centered(240_000L, 0.5, 1_000L)
        assertEquals(119_500L, window.startMs)
        assertEquals(120_500L, window.endMs)

        val opening = AudioIndexWindows.centered(240_000L, 0.0, 1_000L)
        assertEquals(0L, opening.startMs)

        val closing = AudioIndexWindows.centered(240_000L, 1.0, 1_000L)
        assertEquals(239_000L, closing.startMs)
    }

    @Test
    fun aSongShorterThanTheWindowIsCoveredWhole() {
        val window = AudioIndexWindows.anchored(4_000L, 0.45, 24_000L)
        assertEquals(0L, window.startMs)
        assertEquals(4_000L, window.spanMs)
    }
}

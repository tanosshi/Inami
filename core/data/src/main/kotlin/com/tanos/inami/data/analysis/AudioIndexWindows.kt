package com.tanos.inami.data.analysis

/** Where one analysis window starts and how much of the song it covers. */
data class AnalysisWindow(val startMs: Long, val spanMs: Long) {
    val endMs: Long get() = startMs + spanMs
}

/**
 * Window geometry for the audio index. Every window must lie inside the file: a seek past the end decodes nothing, and a
 * window that starts before the file does would count silence as music.
 */
object AudioIndexWindows {
    /** A window anchored at a fraction of the song, clamped so it never runs past the end. */
    fun anchored(durationMs: Long, fraction: Double, spanMs: Long): AnalysisWindow {
        val span = spanMs.coerceIn(1L, durationMs.coerceAtLeast(1L))
        val latest = (durationMs - span).coerceAtLeast(0L)
        val start = (durationMs.toDouble() * fraction).toLong().coerceIn(0L, latest)
        return AnalysisWindow(start, span)
    }

    /** A window centred on a fraction of the song, pulled back so both edges stay inside the file. */
    fun centered(durationMs: Long, fraction: Double, spanMs: Long): AnalysisWindow {
        val span = spanMs.coerceIn(1L, durationMs.coerceAtLeast(1L))
        val latest = (durationMs - span).coerceAtLeast(0L)
        val start = ((durationMs.toDouble() * fraction).toLong() - span / 2).coerceIn(0L, latest)
        return AnalysisWindow(start, span)
    }
}

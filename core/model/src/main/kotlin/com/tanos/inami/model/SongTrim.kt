package com.tanos.inami.model

/**
 * The part of a song that plays, in the song's own time. [durationMs] is the length of the whole song when it was
 * trimmed; an [endMs] equal to it means the song plays to its real end.
 */
data class SongTrim(val startMs: Long, val endMs: Long, val durationMs: Long) {
    val cutsEnd: Boolean get() = endMs < durationMs

    val rangeText: String get() = "${clock(startMs)}–${clock(endMs)}"

    companion object {
        /** Shorter parts than this would end before a fade or the next song's loading is done. */
        const val MIN_LENGTH_MS = 5_000L

        /** Null when the range covers the whole song, because then there is nothing to trim. */
        fun of(startMs: Long, endMs: Long, durationMs: Long): SongTrim? {
            if (durationMs < MIN_LENGTH_MS) return null
            val start = startMs.coerceIn(0L, durationMs - MIN_LENGTH_MS)
            val end = endMs.coerceIn(start + MIN_LENGTH_MS, durationMs)
            return if (start == 0L && end == durationMs) null else SongTrim(start, end, durationMs)
        }

        private fun clock(ms: Long): String {
            val seconds = ms / 1_000
            val rest = "%02d:%02d".format(seconds / 60 % 60, seconds % 60)
            return if (seconds >= 3_600) "${seconds / 3_600}:$rest" else rest.removePrefix("0")
        }
    }
}

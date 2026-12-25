package com.tanos.inami.network

/** Which of a song's formats to play: the one with [itag] when it is still offered, else the best or, when [light], a small one. */
data class StreamPick(val itag: Int? = null, val light: Boolean = false)

/**
 * The best format that still counts as small, so speech and music stay clean on mobile data. Without one, the
 * smallest format there is; without known sizes, null.
 */
fun <T> List<T>.lightestStream(bitsPerSecond: (T) -> Long): T? {
    val sized = filter { bitsPerSecond(it) > 0 }
    return sized.filter { bitsPerSecond(it) <= LIGHT_STREAM_BITS_PER_SECOND }.maxByOrNull(bitsPerSecond)
        ?: sized.minByOrNull(bitsPerSecond)
}

const val LIGHT_STREAM_KBPS = 96
private const val LIGHT_STREAM_BITS_PER_SECOND = LIGHT_STREAM_KBPS * 1_000L

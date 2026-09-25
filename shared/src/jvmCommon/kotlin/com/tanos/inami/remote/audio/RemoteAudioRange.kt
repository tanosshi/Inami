package com.tanos.inami.remote.audio

sealed interface RemoteAudioRange {
    val contentLength: Long

    data class Full(
        override val contentLength: Long,
    ) : RemoteAudioRange

    data class Partial(
        val startInclusive: Long,
        val endInclusive: Long,
        val totalLength: Long,
    ) : RemoteAudioRange {
        override val contentLength: Long = endInclusive - startInclusive + 1L
        val contentRangeHeader: String = "bytes $startInclusive-$endInclusive/$totalLength"
    }

    data class Unsatisfiable(
        val totalLength: Long,
    ) : RemoteAudioRange {
        override val contentLength: Long = 0L
        val contentRangeHeader: String = "bytes */$totalLength"
    }
}

/**
 * Single byte ranges per RFC 9110 §14. A header that cannot be parsed, or asks for several ranges, is
 * ignored and the whole file is served (200), as the RFC allows; only a well-formed range that lies
 * entirely past the end of the file is unsatisfiable (416).
 */
object RemoteAudioRangeParser {
    fun parse(rangeHeader: String?, totalLength: Long): RemoteAudioRange {
        require(totalLength >= 0L) { "Total length must not be negative" }
        val full = RemoteAudioRange.Full(totalLength)
        if (rangeHeader == null) return full

        val value = rangeHeader.trim()
        if (!value.startsWith("bytes=", ignoreCase = true)) return full
        val range = value.substringAfter('=').trim()
        if (range.isEmpty() || ',' in range || range.count { it == '-' } != 1) return full

        val (startText, endText) = range.split('-', limit = 2).map(String::trim)
        return if (startText.isEmpty()) suffix(endText, totalLength, full) else startEnd(startText, endText, totalLength, full)
    }

    private fun suffix(suffixText: String, totalLength: Long, full: RemoteAudioRange.Full): RemoteAudioRange {
        val suffixLength = suffixText.toLongOrNull()?.takeIf { it >= 0 && suffixText.all(Char::isDigit) } ?: return full
        if (suffixLength == 0L || totalLength == 0L) return RemoteAudioRange.Unsatisfiable(totalLength)
        val actualLength = minOf(suffixLength, totalLength)
        return RemoteAudioRange.Partial(totalLength - actualLength, totalLength - 1L, totalLength)
    }

    private fun startEnd(startText: String, endText: String, totalLength: Long, full: RemoteAudioRange.Full): RemoteAudioRange {
        val start = startText.takeIf { it.all(Char::isDigit) }?.toLongOrNull() ?: return full
        val end = if (endText.isEmpty()) null else endText.takeIf { it.all(Char::isDigit) }?.toLongOrNull() ?: return full
        // "last < first" is a syntax error, not an unsatisfiable range.
        if (end != null && end < start) return full
        if (start >= totalLength) return RemoteAudioRange.Unsatisfiable(totalLength)
        return RemoteAudioRange.Partial(start, minOf(end ?: (totalLength - 1L), totalLength - 1L), totalLength)
    }
}

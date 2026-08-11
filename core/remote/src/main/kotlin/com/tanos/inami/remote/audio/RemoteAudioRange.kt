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

object RemoteAudioRangeParser {
    fun parse(rangeHeader: String?, totalLength: Long): RemoteAudioRange {
        require(totalLength >= 0L) { "Total length must not be negative" }
        if (rangeHeader == null) return RemoteAudioRange.Full(totalLength)
        if (totalLength == 0L) return RemoteAudioRange.Unsatisfiable(totalLength)

        val value = rangeHeader.trim()
        if (!value.startsWith("bytes=", ignoreCase = true)) {
            return RemoteAudioRange.Unsatisfiable(totalLength)
        }

        val range = value.substringAfter('=').trim()
        if (range.isEmpty() || ',' in range || range.count { it == '-' } != 1) {
            return RemoteAudioRange.Unsatisfiable(totalLength)
        }

        val (startText, endText) = range.split('-', limit = 2).map(String::trim)
        return when {
            startText.isEmpty() -> parseSuffix(endText, totalLength)
            else -> parseStartEnd(startText, endText, totalLength)
        }
    }

    private fun parseSuffix(suffixText: String, totalLength: Long): RemoteAudioRange {
        val suffixLength = suffixText.toLongOrNull()
            ?: return RemoteAudioRange.Unsatisfiable(totalLength)
        if (suffixLength <= 0L) return RemoteAudioRange.Unsatisfiable(totalLength)

        val actualLength = minOf(suffixLength, totalLength)
        return RemoteAudioRange.Partial(
            startInclusive = totalLength - actualLength,
            endInclusive = totalLength - 1L,
            totalLength = totalLength,
        )
    }

    private fun parseStartEnd(
        startText: String,
        endText: String,
        totalLength: Long,
    ): RemoteAudioRange {
        val start = startText.toLongOrNull()
            ?: return RemoteAudioRange.Unsatisfiable(totalLength)
        if (start < 0L || start >= totalLength) {
            return RemoteAudioRange.Unsatisfiable(totalLength)
        }

        val requestedEnd = if (endText.isEmpty()) {
            totalLength - 1L
        } else {
            endText.toLongOrNull() ?: return RemoteAudioRange.Unsatisfiable(totalLength)
        }
        if (requestedEnd < start) return RemoteAudioRange.Unsatisfiable(totalLength)

        return RemoteAudioRange.Partial(
            startInclusive = start,
            endInclusive = minOf(requestedEnd, totalLength - 1L),
            totalLength = totalLength,
        )
    }
}

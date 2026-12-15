package com.tanos.inami.data

private val CLOCK_TIME = Regex("""(?<![\d:])(?:(\d{1,3}):)?([0-5]?\d):([0-5]\d)(?![\d:])""")

private const val MILLIS_PER_SECOND = 1_000L

fun commentMomentMs(text: String): Long? {
    val match = CLOCK_TIME.find(text) ?: return null
    val hours = match.groupValues[1].toLongOrNull() ?: 0L
    val minutes = match.groupValues[2].toLongOrNull() ?: return null
    val seconds = match.groupValues[3].toLongOrNull() ?: return null
    val total = hours * 3_600L + minutes * 60L + seconds
    return total.takeIf { it <= Long.MAX_VALUE / MILLIS_PER_SECOND }?.times(MILLIS_PER_SECOND)
}

fun EnrichedComment.withMomentFromText(): EnrichedComment {
    if (streamPositionMs != null || !provider.contains("youtube", ignoreCase = true)) return this
    val position = commentMomentMs(text) ?: return this
    return copy(streamPositionMs = position)
}

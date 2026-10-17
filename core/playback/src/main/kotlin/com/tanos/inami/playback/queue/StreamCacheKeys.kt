package com.tanos.inami.playback.queue

import com.tanos.inami.network.isGoogleVideoUrl
import com.tanos.inami.network.streamContentLengthOf
import com.tanos.inami.network.streamItagOf
import com.tanos.inami.network.streamUrlParam
import com.tanos.inami.network.youtubeVideoIdOf

/**
 * The media cache key for a YouTube stream. Its URL changes on every resolve, but the video, the format and the file
 * length name the same bytes, so a replay or a refreshed URL reads what an earlier play already downloaded.
 * Null for anything else, which keeps the URL as its key.
 */
internal fun stableStreamCacheKey(streamUrl: String, sourceUrl: String?): String? {
    if (!isGoogleVideoUrl(streamUrl)) return null
    val videoId = sourceUrl?.let(::youtubeVideoIdOf) ?: return null
    val itag = streamItagOf(streamUrl) ?: return null
    val length = streamContentLengthOf(streamUrl) ?: return null
    return "yt:$videoId:$itag:$length"
}

internal fun streamHeadBytes(streamUrl: String, seconds: Int): Long {
    val length = streamContentLengthOf(streamUrl)
    val durationSeconds = streamUrlParam(streamUrl, "dur")?.toDoubleOrNull()?.takeIf { it > 0.0 }
    val estimate = if (length != null && durationSeconds != null) {
        (length / durationSeconds * seconds).toLong()
    } else {
        DEFAULT_HEAD_BYTES
    }
    return estimate.coerceIn(MIN_HEAD_BYTES, MAX_HEAD_BYTES).let { if (length != null) minOf(it, length) else it }
}

private const val DEFAULT_HEAD_BYTES = 256L * 1024L
private const val MIN_HEAD_BYTES = 96L * 1024L
private const val MAX_HEAD_BYTES = 512L * 1024L

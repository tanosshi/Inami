package com.tanos.inami.network

import com.tanos.inami.common.InamiConstants

internal fun streamPlaybackHeaders(): Map<String, String> = mapOf(
    "User-Agent" to InamiConstants.BROWSER_USER_AGENT,
    "Referer" to InamiConstants.YOUTUBE_ORIGIN,
    "Origin" to InamiConstants.YOUTUBE_ORIGIN,
)

internal fun expiryFromUrl(url: String?): Long? {
    if (url.isNullOrBlank()) return null
    val match = Regex("[?&]expire=(\\d+)").find(url) ?: return null
    val seconds = match.groupValues.getOrNull(1)?.toLongOrNull() ?: return null
    return seconds * 1000L
}

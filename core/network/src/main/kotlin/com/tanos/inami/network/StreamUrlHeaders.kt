package com.tanos.inami.network

import com.tanos.inami.common.InamiConstants
import java.net.URLDecoder
import java.util.Base64

fun streamPlaybackHeaders(): Map<String, String> = mapOf(
    "User-Agent" to InamiConstants.BROWSER_USER_AGENT,
    "Referer" to InamiConstants.YOUTUBE_ORIGIN,
    "Origin" to InamiConstants.YOUTUBE_ORIGIN,
)

fun soundCloudPlaybackHeaders(): Map<String, String> = mapOf(
    "User-Agent" to InamiConstants.BROWSER_USER_AGENT,
    "Referer" to "$SOUNDCLOUD_ORIGIN/",
    "Origin" to SOUNDCLOUD_ORIGIN,
)

const val SOUNDCLOUD_ORIGIN = "https://soundcloud.com"

private val EXPIRY_PARAM = Regex("[?&](?:expire|expires|Expires)=(\\d+)")
private val POLICY_PARAM = Regex("[?&]Policy=([^&]+)")
private val POLICY_EPOCH = Regex("\"AWS:EpochTime\"\\s*:\\s*(\\d+)")

fun expiryFromUrl(url: String?): Long? {
    if (url.isNullOrBlank()) return null
    EXPIRY_PARAM.find(url)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { return it * 1000L }
    return cloudFrontPolicyExpiry(url)
}

internal fun cloudFrontPolicyExpiry(url: String): Long? {
    val encoded = POLICY_PARAM.find(url)?.groupValues?.getOrNull(1) ?: return null
    val decoded = runCatching {
        val unescaped = URLDecoder.decode(encoded, "UTF-8").replace('~', '=')
        String(Base64.getUrlDecoder().decode(unescaped))
    }.getOrNull() ?: return null
    return POLICY_EPOCH.find(decoded)?.groupValues?.getOrNull(1)?.toLongOrNull()?.times(1000L)
}

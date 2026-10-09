package com.tanos.inami.network

import java.net.URI

private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

/** The video ID in a YouTube or YouTube Music watch, share, shorts, live or embed URL, or null for anything else. */
fun youtubeVideoIdOf(url: String): String? {
    val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
    val host = uri.host?.lowercase()?.trimEnd('.') ?: return null
    val path = uri.path.orEmpty()
    val candidate = when {
        host == "youtu.be" -> path.trim('/').substringBefore('/')
        host == "youtube.com" || host.endsWith(".youtube.com") || host.endsWith("youtube-nocookie.com") -> when {
            path.trimEnd('/') == "/watch" -> uri.rawQuery.orEmpty()
                .split('&')
                .firstOrNull { it.startsWith("v=") }
                ?.removePrefix("v=")
            path.startsWith("/shorts/") || path.startsWith("/live/") || path.startsWith("/embed/") ->
                path.split('/').getOrNull(2)
            else -> null
        }
        else -> null
    }
    return candidate?.takeIf(VIDEO_ID::matches)
}

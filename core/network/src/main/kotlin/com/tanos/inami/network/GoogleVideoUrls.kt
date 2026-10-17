package com.tanos.inami.network

fun streamUrlParam(url: String, name: String): String? {
    val query = url.substringAfter('?', "").substringBefore('#')
    if (query.isEmpty()) return null
    val prefix = "$name="
    return query.splitToSequence('&')
        .firstOrNull { it.startsWith(prefix) }
        ?.removePrefix(prefix)
        ?.let { runCatching { java.net.URLDecoder.decode(it, Charsets.UTF_8.name()) }.getOrNull() }
        ?.takeIf(String::isNotBlank)
}

fun isGoogleVideoUrl(url: String): Boolean {
    val host = runCatching { java.net.URI(url).host }.getOrNull()?.lowercase() ?: return false
    return host == "googlevideo.com" || host.endsWith(".googlevideo.com")
}

/** YouTube's format number for a googlevideo URL: the same itag of the same video always serves the same file. */
fun streamItagOf(url: String): Int? = streamUrlParam(url, "itag")?.toIntOrNull()

fun streamContentLengthOf(url: String): Long? = streamUrlParam(url, "clen")?.toLongOrNull()?.takeIf { it > 0 }

/** The address a googlevideo URL was issued to; YouTube refuses the URL from any other address. */
fun streamClientIpOf(url: String): String? = if (isGoogleVideoUrl(url)) streamUrlParam(url, "ip") else null

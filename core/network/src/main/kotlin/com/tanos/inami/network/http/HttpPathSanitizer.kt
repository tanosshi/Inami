package com.tanos.inami.network.http

private val CONTENT_ID_KEYS = setOf(
    "track", "tracks", "song", "songs", "album", "albums", "artist", "artists",
    "playlist", "playlists", "user", "users", "video", "videos", "vi", "vi_webp",
)

private val LONG_TOKEN = Regex("[A-Za-z0-9_-]{20,}")

private val DOTTED_ARTWORK_HOSTS = listOf("mzstatic.com", "sndcdn.com")

fun sanitizeHttpPath(path: String, host: String): String {
    if (path.isEmpty()) return ""
    val segments = path.split('/')
    val hostLower = host.lowercase()
    val lastFm = hostLower == "last.fm" || hostLower.endsWith(".last.fm")
    val artworkHost = DOTTED_ARTWORK_HOSTS.any { hostLower == it || hostLower.endsWith(".$it") }
    val out = ArrayList<String>(segments.size)
    for (index in segments.indices) {
        val segment = segments[index]
        val previous = segments.getOrNull(index - 1)?.lowercase().orEmpty()
        val redact = segment.isNotEmpty() && (
            previous in CONTENT_ID_KEYS ||
                (lastFm && (previous == "music" || previous == "user" || previous == "_")) ||
                LONG_TOKEN.matches(segment) ||
                (artworkHost && segment.contains('.')) ||
                (segment.length >= 8 && segment.all { it.isDigit() })
            )
        out += if (redact) ":id" else segment
    }
    return out.joinToString("/").take(80)
}

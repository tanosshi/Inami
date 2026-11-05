package com.tanos.inami.common

import com.tanos.inami.model.StreamSource
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Online songs kept as library rows, like Last.fm favourites the device doesn't have. Their media URI,
 * `inami-stream://<backend>/<encoded source url>`, carries what playback needs to resolve them, so scans keep them
 * and folders, tag reads and file deletes skip them.
 */
object LibraryStreams {
    const val SCHEME = "inami-stream"
    private const val PREFIX = "$SCHEME://"

    /** Lower and upper bound for an indexed `mediaUri` range scan over stream rows. */
    const val URI_LOW = "$SCHEME:"
    const val URI_HIGH = "$SCHEME;"

    /** Above MediaStore ids and the Performance lab's fake rows (from 7e12); SAF ids are negative. */
    private const val ID_BASE = 8_000_000_000_000L

    data class Target(val backend: StreamSource, val sourceUrl: String)

    fun isStream(uri: String?): Boolean = uri != null && uri.startsWith(PREFIX)

    fun uriOf(backend: StreamSource, sourceUrl: String): String =
        "$PREFIX${backend.name}/${URLEncoder.encode(sourceUrl, Charsets.UTF_8.name())}"

    /** Keyed by the song ([songKey] = `onlineTrackKey`), not the upload, so a better pick keeps the same row. */
    fun idOf(songKey: String): Long = ID_BASE + (songKey.hashCode().toLong() and 0x7fffffffL)

    fun isLibraryId(id: Long?): Boolean = id != null && id >= ID_BASE && id <= ID_BASE + 0x7fffffffL

    fun parse(uri: String?): Target? {
        if (uri == null || !uri.startsWith(PREFIX)) return null
        val rest = uri.substring(PREFIX.length)
        val slash = rest.indexOf('/')
        if (slash <= 0) return null
        val backend = StreamSource.entries.firstOrNull { it.name == rest.substring(0, slash) } ?: return null
        val url = runCatching { URLDecoder.decode(rest.substring(slash + 1), Charsets.UTF_8.name()) }.getOrNull()
        return url?.takeIf(String::isNotBlank)?.let { Target(backend, it) }
    }
}

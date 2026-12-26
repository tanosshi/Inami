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

    /** Songs on the user's own servers come by the ten thousand, so theirs is a wider range of its own. */
    private const val OWN_ID_BASE = 9_000_000_000_000L
    private const val OWN_ID_MASK = (1L shl 42) - 1

    private const val OWN_PREFIX = "$SCHEME://SERVER/"

    data class Target(val backend: StreamSource, val sourceUrl: String)

    fun isStream(uri: String?): Boolean = uri != null && uri.startsWith(PREFIX)

    /** A row whose song is on one of the user's own servers or Taildrive. */
    fun isOwn(uri: String?): Boolean = uri != null && uri.startsWith(OWN_PREFIX)

    /** Bounds for a range scan over the own rows whose address starts with [address]. */
    fun ownRange(address: String = ""): Pair<String, String> {
        val low = if (address.isEmpty()) OWN_PREFIX else uriOf(StreamSource.SERVER, address)
        return low to low.dropLast(1) + (low.last() + 1)
    }

    fun uriOf(backend: StreamSource, sourceUrl: String): String =
        "$PREFIX${backend.name}/${URLEncoder.encode(sourceUrl, Charsets.UTF_8.name())}"

    /** Keyed by the song ([songKey] = `onlineTrackKey`), not the upload, so a better pick keeps the same row. */
    fun idOf(songKey: String): Long = ID_BASE + (songKey.hashCode().toLong() and 0x7fffffffL)

    /** Keyed by the song's address: the same title can be on a server more than once. */
    fun ownIdOf(address: String): Long {
        var hash = FNV_OFFSET
        for (byte in address.toByteArray()) hash = (hash xor (byte.toLong() and 0xff)) * FNV_PRIME
        return OWN_ID_BASE + ((hash xor (hash ushr 42)) and OWN_ID_MASK)
    }

    fun isLibraryId(id: Long?): Boolean =
        id != null && (id in ID_BASE..ID_BASE + 0x7fffffffL || id in OWN_ID_BASE..OWN_ID_BASE + OWN_ID_MASK)

    fun parse(uri: String?): Target? {
        if (uri == null || !uri.startsWith(PREFIX)) return null
        val rest = uri.substring(PREFIX.length)
        val slash = rest.indexOf('/')
        if (slash <= 0) return null
        val backend = StreamSource.entries.firstOrNull { it.name == rest.substring(0, slash) } ?: return null
        val url = runCatching { URLDecoder.decode(rest.substring(slash + 1), Charsets.UTF_8.name()) }.getOrNull()
        return url?.takeIf(String::isNotBlank)?.let { Target(backend, it) }
    }

    private const val FNV_OFFSET = -0x340d631b7bdddcdbL
    private const val FNV_PRIME = 0x100000001b3L
}

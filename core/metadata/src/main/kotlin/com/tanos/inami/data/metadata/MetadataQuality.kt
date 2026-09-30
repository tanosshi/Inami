package com.tanos.inami.data.metadata

import com.tanos.inami.common.unescapeHtml
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.math.min

private val FAULTY_UNICODE = Regex("[^\\u0000-\\u007F]|_")

fun hasFaultyUnicode(text: String): Boolean = FAULTY_UNICODE.containsMatchIn(text)

fun String.metaEncoded(): String = URLEncoder.encode(this, StandardCharsets.UTF_8.toString())

fun metaSimilarity(a: String, b: String): Double {
    val left = a.lowercase()
    val right = b.lowercase()
    val longer = if (left.length > right.length) left else right
    val shorter = if (left.length > right.length) right else left
    if (longer.isEmpty()) return 1.0
    return (longer.length - metaEditDistance(longer, shorter)).toDouble() / longer.length
}

fun metaEditDistance(a: String, b: String): Int {
    val costs = IntArray(b.length + 1)
    for (i in 0..a.length) {
        var lastValue = i
        for (j in 0..b.length) {
            if (i == 0) {
                costs[j] = j
            } else if (j > 0) {
                var newValue = costs[j - 1]
                if (a[i - 1] != b[j - 1]) {
                    newValue = min(min(newValue, lastValue), costs[j]) + 1
                }
                costs[j - 1] = lastValue
                lastValue = newValue
            }
        }
        if (i > 0) costs[b.length] = lastValue
    }
    return costs[b.length]
}

fun String.isMetaUnknownArtist(): Boolean {
    return isBlank() ||
        equals("Unknown Artist", true) ||
        equals("Various Artists", true) ||
        equals("<Unknown>", true)
}

private val ARTIST_CHANNEL_SUFFIXES = listOf(
    "officialchannel",
    "officialmusic",
    "official",
    "records",
    "music",
    "topic",
    "vevo",
    "tv",
)

internal fun String.isLikelyArtistChannel(artist: String): Boolean {
    val channelKey = metadataIdentityKey()
    val artistKey = artist.metadataIdentityKey()
    if (channelKey.isBlank() || artistKey.isBlank()) return false
    return channelKey == artistKey || ARTIST_CHANNEL_SUFFIXES.any { suffix ->
        channelKey.removeSuffix(suffix) == artistKey
    }
}

private fun String.metadataIdentityKey(): String =
    lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "")

fun String.cleanLyricsText(): String {
    val lines = unescapeHtml()
        .replace("\\n", "\n")
        .replace("\r\n", "\n")
        .lineSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .filterNot {
            it.contains("[by:") ||
                Regex("(作词|作曲|Producer|Writer)\\s*[:：]", RegexOption.IGNORE_CASE).containsMatchIn(it)
        }

    val seenTimestamps = mutableSetOf<String>()
    val cleaned = mutableListOf<String>()
    for (line in lines) {
        val timestamp = Regex("^\\[(\\d{2}:\\d{2}\\.\\d{2,3})]").find(line)?.groupValues?.getOrNull(1)
        if (timestamp != null && !seenTimestamps.add(timestamp)) break
        cleaned += line
    }
    return cleaned.joinToString("\n").ifBlank { this.trim() }
}

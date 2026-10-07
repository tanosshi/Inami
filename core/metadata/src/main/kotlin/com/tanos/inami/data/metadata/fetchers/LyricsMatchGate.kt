package com.tanos.inami.data.metadata.fetchers

import kotlin.math.abs
import kotlin.math.max

/**
 * Hard checks a lyrics hit must pass before scoring. Title similarity alone let through same-artist neighbours
 * ("Part 3" for "Part 5"), other artists' songs with similar names, and lyrics far longer than the track.
 */
internal object LyricsMatchGate {

    fun numbersAgree(requestedTitle: String, foundTitle: String?): Boolean {
        if (foundTitle.isNullOrBlank()) return true
        return numbersOf(requestedTitle) == numbersOf(foundTitle)
    }

    /**
     * Artists sharing no word are different artists. Names in different scripts (青葉市子 / Ichiko Aoba) cannot be
     * compared this way and pass, as does a provider that does not report an artist.
     */
    fun artistAgrees(requestedArtist: String, foundArtist: String?): Boolean {
        if (foundArtist.isNullOrBlank() || requestedArtist.isBlank()) return true
        val wanted = wordsOf(requestedArtist)
        val found = wordsOf(foundArtist)
        if (wanted.isEmpty() || found.isEmpty()) return true
        if (isLatin(requestedArtist) != isLatin(foundArtist)) return true
        return wanted.any { it in found } ||
            compact(requestedArtist).let { a -> compact(foundArtist).let { b -> a.contains(b) || b.contains(a) } }
    }

    fun durationAgrees(playbackDurationMs: Long?, foundDurationMs: Long?, lastLyricMs: Long?): Boolean {
        val playback = playbackDurationMs?.takeIf { it > 0 } ?: return true
        if (foundDurationMs != null && foundDurationMs > 0 &&
            abs(foundDurationMs - playback) > max(DURATION_SLACK_MS, (playback * DURATION_SLACK_RATIO).toLong())
        ) {
            return false
        }
        return lastLyricMs == null || lastLyricMs <= playback + LYRIC_OVERRUN_MS
    }

    private fun numbersOf(title: String): List<Int> =
        NUMBER.findAll(BRACKETED.replace(title, " ")).mapNotNull { it.value.toIntOrNull() }.toList()

    private fun wordsOf(name: String): Set<String> =
        name.lowercase().split(NON_WORD).filter { it.length >= 2 && it !in ARTIST_FILLER }.toSet()

    private fun compact(name: String): String = name.lowercase().replace(NON_WORD, "")

    private fun isLatin(text: String): Boolean = text.any { it.isLetter() && it.code <= LATIN_LIMIT }

    private val BRACKETED = Regex("""[\(\[\{][^)\]\}]*[\)\]\}]""")
    private val NUMBER = Regex("""\d+""")
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val ARTIST_FILLER = setOf("the", "and", "feat", "ft", "with", "vs", "x")
    private const val LATIN_LIMIT = 0x024F
    private const val DURATION_SLACK_MS = 20_000L
    private const val DURATION_SLACK_RATIO = 0.15
    private const val LYRIC_OVERRUN_MS = 20_000L
}

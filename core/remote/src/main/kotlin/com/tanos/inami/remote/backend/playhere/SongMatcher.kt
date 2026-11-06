package com.tanos.inami.remote.backend.playhere

import com.tanos.inami.model.ArtistCredit
import java.text.Normalizer
import kotlin.math.abs

/**
 * Decides whether two descriptions name the same recording (D4, I06): this device's copy of another
 * device's song, or an online track for it. Unicode-aware (NFKC, case folding, accents removed, any
 * script's letters and digits), so "Café", "CAFE" and full-width "ＣＡＦＥ" match, and CJK titles compare
 * by their own characters.
 */
object SongMatcher {
    data class Track(val title: String, val artists: List<String>, val album: String? = null, val durationMs: Long? = null)

    /** 0..1. 0.90 and above is the same song; 0.80 to 0.90 is likely; below that is a different song. */
    fun score(wanted: Track, candidate: Track): Double {
        val wantedTitle = normalize(stripVersionTags(wanted.title))
        val candidateTitle = normalize(stripVersionTags(candidate.title))
        if (wantedTitle.isEmpty() || candidateTitle.isEmpty()) return 0.0
        val title = similarity(wantedTitle, candidateTitle)
        val artist = artistScore(wanted.artists, candidate.artists)
        val duration = durationScore(wanted.durationMs, candidate.durationMs)
        var total = when {
            artist == null && duration == null -> title
            artist == null -> title * 0.75 + duration!! * 0.25
            duration == null -> title * 0.7 + artist * 0.3
            else -> title * 0.55 + artist * 0.25 + duration * 0.2
        }
        // A live take, remix or cover is a different recording even with the same title.
        if (versionMarkers(wanted.title) != versionMarkers(candidate.title)) total *= VERSION_PENALTY
        val album = wanted.album?.let(::normalize)?.takeIf(String::isNotEmpty)
        val otherAlbum = candidate.album?.let(::normalize)?.takeIf(String::isNotEmpty)
        if (album != null && album == otherAlbum) total = minOf(1.0, total + 0.03)
        return total.coerceIn(0.0, 1.0)
    }

    /** NFKC, case-folded, accents removed, punctuation collapsed to single spaces. */
    fun normalize(value: String): String {
        val decomposed = Normalizer.normalize(Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(), Normalizer.Form.NFD)
        val builder = StringBuilder(decomposed.length)
        var space = false
        for (ch in decomposed) {
            when {
                Character.getType(ch) == Character.NON_SPACING_MARK.toInt() -> Unit
                ch == '\'' || ch == '’' -> Unit
                ch.isLetterOrDigit() -> { builder.append(ch); space = false }
                !space && builder.isNotEmpty() -> { builder.append(' '); space = true }
            }
        }
        return Normalizer.normalize(builder.toString().trim(), Normalizer.Form.NFC)
    }

    /** Drops "(feat. X)", "[Remastered 2011]", "- Radio Edit" style decorations that do not change the song. */
    fun stripVersionTags(title: String): String {
        var result = title.replace(BRACKETED_NEUTRAL, " ")
        result = result.replace(TRAILING_NEUTRAL, "")
        return result.trim().ifEmpty { title }
    }

    private fun versionMarkers(title: String): Set<String> {
        val words = normalize(title)
        return VERSION_MARKERS.filterTo(mutableSetOf()) { marker -> Regex("(^| )$marker( |$)").containsMatchIn(words) }
    }

    private fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.replace(" ", "") == b.replace(" ", "")) return 0.97
        // Scripts without spaces (CJK) compare by characters, others by words.
        val aTokens = tokens(a)
        val bTokens = tokens(b)
        val common = aTokens.intersect(bTokens).size.toDouble()
        val jaccard = if (aTokens.isEmpty() || bTokens.isEmpty()) 0.0 else common / (aTokens union bTokens).size
        val contained = if (a.contains(b) || b.contains(a)) 0.85 * minOf(a.length, b.length) / maxOf(a.length, b.length) + 0.1 else 0.0
        return maxOf(jaccard, contained, bigramDice(a, b) * 0.95)
    }

    private fun tokens(value: String): Set<String> =
        if (value.any { Character.isIdeographic(it.code) }) value.filter { !it.isWhitespace() }.map(Char::toString).toSet()
        else value.split(' ').filter(String::isNotEmpty).toSet()

    private fun bigramDice(a: String, b: String): Double {
        fun grams(s: String) = s.replace(" ", "").windowed(2).groupingBy { it }.eachCount()
        val ga = grams(a)
        val gb = grams(b)
        val total = ga.values.sum() + gb.values.sum()
        if (total == 0) return 0.0
        val shared = ga.entries.sumOf { (gram, count) -> minOf(count, gb[gram] ?: 0) }
        return 2.0 * shared / total
    }

    private fun artistScore(wanted: List<String>, candidate: List<String>): Double? {
        val a = wanted.flatMap(::splitArtists).map(::normalize).filter(String::isNotEmpty).toSet()
        val b = candidate.flatMap(::splitArtists).map(::normalize).filter(String::isNotEmpty).toSet()
        if (a.isEmpty() || b.isEmpty()) return null
        if (a.intersect(b).isNotEmpty()) return 1.0
        return a.maxOf { x -> b.maxOf { y -> similarity(x, y) } }
    }

    private fun splitArtists(value: String): List<String> = ArtistCredit.splitOn(value, ARTIST_SEPARATORS)

    private fun durationScore(a: Long?, b: Long?): Double? {
        if (a == null || b == null || a <= 0 || b <= 0) return null
        val difference = abs(a - b)
        return when {
            difference <= 2_000 -> 1.0
            difference <= 5_000 -> 0.85
            difference <= 10_000 -> 0.6
            difference <= 30_000 -> 0.2
            else -> 0.0
        }
    }

    const val SAME_SONG = 0.90
    const val LIKELY = 0.80
    private const val VERSION_PENALTY = 0.6
    private val VERSION_MARKERS = listOf("live", "remix", "cover", "karaoke", "instrumental", "sped up", "slowed", "nightcore", "acoustic")
    private val BRACKETED_NEUTRAL = Regex("""[(\[][^)\]]*(feat\.?|ft\.?|remaster(ed)?|radio edit|single version|album version|explicit|clean|official( music)? (video|audio)|lyrics?)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val TRAILING_NEUTRAL = Regex("""\s+-\s+(remaster(ed)?( \d{4})?|radio edit|single version|album version)\s*$""", RegexOption.IGNORE_CASE)
    private val ARTIST_SEPARATORS = Regex("""\s*(,|&| and | x | feat\.? | ft\.? |/|;)\s*""", RegexOption.IGNORE_CASE)
}

package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SpotifyImportTrack
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/**
 * Picks the closest YouTube Music search result for a Spotify song: exact titles win, artist agreement
 * confirms them, and a near-identical duration breaks ties. A wrong cover cannot outrank the real song
 * on title alone when its artist or duration disagrees.
 */
internal fun spotifyMatchScore(candidate: RemoteTrack, track: SpotifyImportTrack): Int {
    val wantedTitle = normalizeForMatch(track.title)
    val candidateTitle = normalizeForMatch(candidate.title)
    if (wantedTitle.isBlank() || candidateTitle.isBlank()) return 0
    val titleScore = when {
        candidateTitle == wantedTitle -> TITLE_EXACT
        containsMostOf(candidateTitle, wantedTitle) -> TITLE_CONTAINS
        else -> return 0
    }
    val artistScore = if (artistAgrees(candidate.artist, track.artist)) ARTIST_MATCH else 0
    val durationScore = durationScore(candidate.durationMs, track.durationMs)
    // Same title alone is not enough: karaoke, covers and live versions share titles.
    if (artistScore == 0 && durationScore == 0) return 0
    return titleScore + artistScore + durationScore
}

internal fun normalizeForMatch(value: String): String {
    val withoutQualifiers = TRAILING_QUALIFIER.replace(BRACKETED.replace(value, " "), " ")
    val decomposed = Normalizer.normalize(withoutQualifiers, Normalizer.Form.NFD)
    return decomposed
        .replace(NON_WORD, " ")
        .lowercase(Locale.ROOT)
        .trim()
        .replace(WHITESPACE, " ")
}

private fun containsMostOf(candidate: String, wanted: String): Boolean {
    if (!candidate.contains(wanted) && !wanted.contains(candidate)) return false
    val shorter = minOf(candidate.length, wanted.length)
    val longer = maxOf(candidate.length, wanted.length)
    return longer > 0 && shorter * 100 / longer >= 70
}

private fun artistAgrees(candidate: String?, wanted: String): Boolean {
    val allWantedTokens = normalizeForMatch(wanted).split(' ')
    // Short stage names (U2, AC/DC) keep their tokens instead of becoming unmatchable.
    val wantedTokens = allWantedTokens
        .filter { it.length >= 3 && it != "the" }
        .ifEmpty { allWantedTokens }
    val candidateTokens = normalizeForMatch(candidate.orEmpty()).split(' ').toSet()
    return wantedTokens.any { wantedToken ->
        candidateTokens.any { candidateToken ->
            candidateToken == wantedToken || isNearSpelling(candidateToken, wantedToken)
        }
    }
}

/** "Beatle"/"Beatles" yes, "Radio"/"Radiohead" no. */
private fun isNearSpelling(candidate: String, wanted: String): Boolean {
    if (candidate.length < 4 || wanted.length < 4) return false
    if (abs(candidate.length - wanted.length) > 2) return false
    return candidate.startsWith(wanted) || wanted.startsWith(candidate)
}

private fun durationScore(candidateMs: Long, wantedMs: Long): Int {
    if (candidateMs <= 0L || wantedMs <= 0L) return 0
    return when {
        abs(candidateMs - wantedMs) <= 2_000L -> DURATION_CLOSE
        abs(candidateMs - wantedMs) <= 10_000L -> DURATION_NEAR
        else -> 0
    }
}

/** Below this score a search result is more likely a different recording than the requested song. */
internal const val SPOTIFY_MATCH_THRESHOLD = 55
internal const val SPOTIFY_MATCH_CONCURRENCY = 4
internal const val SPOTIFY_SEARCH_CANDIDATES = 5

internal data class SpotifyMatchOutcome(
    val tracks: List<RemoteTrack>,
    val matchedSongs: Int,
)

private const val TITLE_EXACT = 60
private const val TITLE_CONTAINS = 40
private const val ARTIST_MATCH = 25
private const val DURATION_CLOSE = 15
private const val DURATION_NEAR = 8

private val BRACKETED = Regex("[\\(\\[].*?[\\)\\]]")

/** Edition text that YouTube results usually drop: "Dreams - 2004 Remaster" matches "Dreams". */
private val TRAILING_QUALIFIER = Regex(
    "\\s+-\\s+(?:(?:\\d{4}\\s+)?(?:remaster(?:ed)?|live|radio|edit|version|mix|demo|acoustic|mono|stereo|deluxe|bonus|from|instrumental|soundtrack|single|album|explicit|clean|remix)\\b).*$",
    RegexOption.IGNORE_CASE,
)
private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
private val WHITESPACE = Regex("\\s+")

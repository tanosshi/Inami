package com.tanos.inami.data.internal

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import kotlin.math.abs

/**
 * Picks another upload of [original] from search [candidates]: most of the title's words, about the same length,
 * and never an upload in [excludedIds] (the ones that already failed). The same artist ranks first.
 */
internal fun pickAnotherCopy(
    original: RemoteTrack,
    candidates: List<RemoteTrack>,
    excludedIds: Set<String>,
): RemoteTrack? {
    val titleWords = original.title.matchWords()
    if (titleWords.isEmpty()) return null
    val artistWords = original.artist.orEmpty().matchWords()
    return candidates.asSequence()
        .filter { it.sourceId !in excludedIds && it.sourceUrl.isNotBlank() && it.backend != StreamSource.SOULSEEK }
        .filter { titleOverlap(titleWords, it.title.matchWords()) >= MIN_TITLE_OVERLAP }
        .filter { durationClose(original.durationMs, it.durationMs) }
        .minWithOrNull(
            compareBy<RemoteTrack>(
                { candidate ->
                    val words = candidate.artist.orEmpty().matchWords() + candidate.title.matchWords()
                    if (artistWords.isEmpty() || words.containsAll(artistWords)) 0 else 1
                },
                { candidate -> durationGap(original.durationMs, candidate.durationMs) },
            ),
        )
}

private fun String.matchWords(): Set<String> =
    lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filterTo(HashSet()) { it.isNotEmpty() }

private fun titleOverlap(original: Set<String>, candidate: Set<String>): Double =
    original.count { it in candidate }.toDouble() / original.size

private fun durationGap(original: Long, candidate: Long): Long =
    if (original <= 0L || candidate <= 0L) UNKNOWN_DURATION_GAP else abs(original - candidate)

private fun durationClose(original: Long, candidate: Long): Boolean {
    if (original <= 0L || candidate <= 0L) return true
    return abs(original - candidate) <= maxOf(MIN_DURATION_TOLERANCE_MS, original / 20)
}

private const val MIN_TITLE_OVERLAP = 0.7
private const val MIN_DURATION_TOLERANCE_MS = 5_000L
private const val UNKNOWN_DURATION_GAP = Long.MAX_VALUE / 2

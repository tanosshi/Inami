package com.tanos.inami.data.internal

/**
 * Keeps a ranked list from leaning on one artist: at most [maxPerArtist] songs each (the best ranked stay), the
 * first [limit] of what is left, and no artist twice in a row when another can go between. Songs whose artist is
 * unknown are never capped.
 */
internal fun <T> spreadByArtist(ranked: List<T>, artistOf: (T) -> String?, maxPerArtist: Int, limit: Int): List<T> {
    val counts = HashMap<String, Int>()
    val kept = ArrayList<T>(minOf(limit, ranked.size))
    for (item in ranked) {
        if (kept.size >= limit) break
        val artist = artistOf(item)
        if (artist != null) {
            val count = counts[artist] ?: 0
            if (count >= maxPerArtist) continue
            counts[artist] = count + 1
        }
        kept += item
    }
    val pending = kept.toMutableList()
    val spread = ArrayList<T>(kept.size)
    while (pending.isNotEmpty()) {
        val previous = spread.lastOrNull()?.let(artistOf)
        val next = pending.indexOfFirst { previous == null || artistOf(it) != previous }.takeIf { it >= 0 } ?: 0
        spread += pending.removeAt(next)
    }
    return spread
}

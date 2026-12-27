package com.tanos.inami.feature.library.browse

import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import java.util.Locale
import kotlin.random.Random

internal fun sortAlbums(
    albums: List<Album>,
    state: LibrarySortFilterState,
    habitScores: Map<Long, Double>,
    shuffleSeed: Long,
): List<Album> {
    val byName = compareBy<Album> { it.name.lowercase(Locale.ROOT) }.thenBy(Album::id)
    val sorted = when (state.field) {
        LibrarySortField.ARTIST -> albums.sortedWith(compareBy<Album> { it.artistName.lowercase(Locale.ROOT) }.then(byName))
        LibrarySortField.YEAR -> {
            // Albums without a year come last either way.
            val (dated, undated) = albums.sortedWith(byName).partition { (it.year ?: 0) > 0 }
            val byYear = if (state.direction == LibrarySortDirection.DESCENDING) dated.sortedByDescending { it.year } else dated.sortedBy { it.year }
            return byYear + undated
        }
        // Album ids grow as the library scan finds new albums, so the newest id is the latest addition.
        LibrarySortField.DATE_ADDED -> albums.sortedWith(compareBy<Album> { it.newestId() }.then(byName))
        LibrarySortField.SHUFFLED -> return albums.sortedBy(Album::id).shuffled(Random(shuffleSeed))
        LibrarySortField.USUALLY_PLAYED_NOW -> return albums.sortedWith(
            compareByDescending<Album> { it.habitScore(habitScores) }.then(byName),
        )
        else -> albums.sortedWith(byName)
    }
    return if (state.direction == LibrarySortDirection.DESCENDING) sorted.asReversed() else sorted
}

internal fun sortArtists(
    artists: List<Artist>,
    state: LibrarySortFilterState,
    habitScores: Map<Long, Double>,
    shuffleSeed: Long,
): List<Artist> {
    val byName = compareBy<Artist> { it.name.lowercase(Locale.ROOT) }.thenBy(Artist::id)
    return when (state.field) {
        LibrarySortField.SHUFFLED -> artists.sortedBy(Artist::id).shuffled(Random(shuffleSeed))
        LibrarySortField.USUALLY_PLAYED_NOW -> artists.sortedWith(
            compareByDescending<Artist> { habitScores[it.id] ?: 0.0 }.then(byName),
        )
        else -> artists.sortedWith(byName).let {
            if (state.direction == LibrarySortDirection.DESCENDING) it.asReversed() else it
        }
    }
}

private fun Album.newestId(): Long = maxOf(id, mergedIds.maxOrNull() ?: id)

private fun Album.habitScore(scores: Map<Long, Double>): Double =
    (scores[id] ?: 0.0) + mergedIds.filter { it != id }.sumOf { scores[it] ?: 0.0 }

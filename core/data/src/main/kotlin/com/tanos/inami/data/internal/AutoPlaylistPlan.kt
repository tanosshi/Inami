package com.tanos.inami.data.internal

import com.tanos.inami.model.MIN_AUTO_PLAYLIST_SONGS

/**
 * What Inami remembers about a playlist it fills: the songs it put there ([written], in order), the ones the
 * user took out ([removed]), and whether the user ever changed the songs or their order.
 */
internal data class AutoPlaylistTrack(
    val written: List<Long> = emptyList(),
    val removed: Set<Long> = emptySet(),
    val edited: Boolean = false,
) {
    /**
     * Compares the playlist as it is now with what was written. A song that left the library, so is missing from
     * [inLibrary], was not taken out by the user.
     */
    fun afterEdits(current: List<Long>, inLibrary: Set<Long>, hasOnlineSongs: Boolean): AutoPlaylistTrack {
        val currentSet = current.toHashSet()
        val writtenSet = written.toHashSet()
        val stillHere = written.filter { it in currentSet }
        val takenOut = written.filter { it !in currentSet && it in inLibrary }
        val changed = takenOut.isNotEmpty() || current.any { it !in writtenSet } ||
            current.filter { it in writtenSet } != stillHere
        return AutoPlaylistTrack(
            written = stillHere,
            removed = removed + takenOut - currentSet,
            edited = edited || changed || hasOnlineSongs,
        )
    }
}

internal sealed interface AutoPlaylistPlan {
    /** Too few songs, and nothing of the user's in it: the playlist is not made, or goes away. */
    data object Drop : AutoPlaylistPlan

    data class Write(val songIds: List<Long>, val track: AutoPlaylistTrack) : AutoPlaylistPlan
}

/**
 * An untouched playlist becomes exactly [ranked]. An edited one keeps its songs and order and gets the new songs
 * at the end; once it is full, songs Inami added that no longer rank make room, the user's own never do.
 */
internal fun planAutoPlaylist(
    current: List<Long>,
    track: AutoPlaylistTrack,
    ranked: List<Long>,
    limit: Int,
    isLeftOut: (Long) -> Boolean = { false },
): AutoPlaylistPlan {
    if (!track.edited) {
        val songs = ranked.take(limit)
        return if (songs.size < MIN_AUTO_PLAYLIST_SONGS) {
            AutoPlaylistPlan.Drop
        } else {
            AutoPlaylistPlan.Write(songs, AutoPlaylistTrack(written = songs))
        }
    }
    val currentSet = current.toHashSet()
    val rankedSet = ranked.toHashSet()
    val leftOut = track.written.filterTo(HashSet(), isLeftOut)
    val fresh = ranked.filter { it !in currentSet && it !in track.removed }
    val overflow = (current.size - leftOut.size + fresh.size - limit).coerceIn(0, fresh.size)
    val retired = track.written.filter { it !in rankedSet && it !in leftOut }.take(overflow).toHashSet()
    val kept = current.filter { it !in leftOut && it !in retired }
    val added = fresh.take((limit - kept.size).coerceAtLeast(0))
    return AutoPlaylistPlan.Write(
        songIds = kept + added,
        track = track.copy(written = track.written.filter { it !in leftOut && it !in retired } + added),
    )
}

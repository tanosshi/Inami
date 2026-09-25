package com.tanos.inami.app

import com.tanos.inami.data.MusicRepository
import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf

/**
 * What Home shows, read with bounded repository queries instead of the whole song list, so a large
 * library (local or on another device) is never loaded or cut off just to fill the dashboard.
 * [songCount] is null until the first answer arrives.
 */
data class HomeLibrary(val songCount: Int?, val recentSongs: List<Song>, val suggestions: List<Song>) {
    /** Recent songs first, then suggestions, once each: the queue a Home tap plays. */
    val shown: List<Song> get() = (recentSongs + suggestions).distinctBy(Song::id)

    companion object {
        val Loading = HomeLibrary(null, emptyList(), emptyList())
        const val RECENT = 8
        const val SUGGESTIONS = 9
    }
}

fun homeLibrary(music: MusicRepository?, topSongIds: List<Long>, favoriteSongIds: Set<Long>): Flow<HomeLibrary> {
    music ?: return flowOf(HomeLibrary(0, emptyList(), emptyList()))
    val favourites = favoriteSongIds.sorted().take(HomeLibrary.SUGGESTIONS)
    return combine(
        music.observeSongCount(),
        music.observeRecentlyAddedSongs(HomeLibrary.RECENT),
        music.observeSongs(topSongIds.take(HomeLibrary.SUGGESTIONS)),
        music.observeSongs(favourites),
    ) { count, recent, top, liked ->
        HomeLibrary(count, recent, (top + liked + recent).distinctBy(Song::id).take(HomeLibrary.SUGGESTIONS))
    }
}

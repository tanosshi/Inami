package com.tanos.inami.data.history

import com.tanos.inami.database.LastFmTrackIdentityRow
import com.tanos.inami.database.SongIdentityRow

/** Pairs scrobbled tracks with library songs: exact identity first, then the looser one for tagged titles. */
internal object LastFmLibraryMatcher {

    /** Library song IDs for each scrobbled track key that matched at least one song. */
    fun match(songs: List<SongIdentityRow>, tracks: List<LastFmTrackIdentityRow>): Map<String, List<Long>> {
        val exact = HashMap<String, MutableList<Long>>(songs.size)
        val loose = HashMap<String, MutableList<Long>>(songs.size)
        songs.forEach { song ->
            if (song.title.isBlank() || song.artist.isBlank()) return@forEach
            exact.getOrPut(LastFmTrackIdentity.trackKey(null, song.artist, song.title)) { ArrayList(1) } += song.id
            LastFmTrackIdentity.looseKey(song.artist, song.title)?.let { key ->
                loose.getOrPut(key) { ArrayList(1) } += song.id
            }
        }
        val matches = HashMap<String, List<Long>>()
        tracks.forEach { track ->
            if (track.displayTitle.isBlank() || track.displayArtist.isBlank()) return@forEach
            val songIds = exact[LastFmTrackIdentity.trackKey(null, track.displayArtist, track.displayTitle)]
                ?: LastFmTrackIdentity.looseKey(track.displayArtist, track.displayTitle)?.let(loose::get)
            if (!songIds.isNullOrEmpty()) matches[track.trackKey] = songIds
        }
        return matches
    }
}

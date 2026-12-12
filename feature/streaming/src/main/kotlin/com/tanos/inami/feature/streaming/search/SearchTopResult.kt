package com.tanos.inami.feature.streaming.search

import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.RemoteTrack

private const val MIN_TOP_ARTIST_FANS = 500
private const val SONG_OVERRIDE_FANS = 100_000
private const val LEADING_SONGS_CHECKED = 3
private const val MIN_CREDITING_SONGS = 2

/**
 * The artist worth the "Top result" slot, or null when the query reads as a song.
 * A catalog artist must match the query by name and have a real following; a tiny act sharing a hit song's
 * title ("Fallen Kingdom", "Blinding Lights") loses the slot to the songs.
 */
internal fun topResultArtist(query: String, artists: List<RemoteArtist>, rankedTracks: List<RemoteTrack>): RemoteArtist? {
    val normalizedQuery = query.searchKey()
    if (normalizedQuery.isEmpty()) return null
    val candidate = artists.firstOrNull { it.name.searchKey() == normalizedQuery } ?: artists.firstOrNull() ?: return null
    val name = candidate.name.searchKey()
    if (name != normalizedQuery && !name.startsWith("$normalizedQuery ")) return null
    val fans = candidate.fans ?: return candidate
    val leading = rankedTracks.take(LEADING_SONGS_CHECKED)
    // Deezer barely knows many SoundCloud-first acts ("7DASAI": 16 fans); songs agreeing on the artist vouch instead.
    val songsCreditArtist = name == normalizedQuery && leading.size >= MIN_CREDITING_SONGS &&
        leading.count { track -> " ${track.artist.orEmpty().searchKey()} ".contains(" $name ") } >= MIN_CREDITING_SONGS
    if (songsCreditArtist) return candidate
    if (fans < MIN_TOP_ARTIST_FANS) return null
    val songClaimsQuery = leading.any { track ->
        track.title.searchKey() == normalizedQuery && name !in track.artist.orEmpty().searchKey()
    }
    return candidate.takeUnless { songClaimsQuery && fans < SONG_OVERRIDE_FANS }
}

private fun String.searchKey(): String = lowercase().replace(NON_WORD, " ").trim()

private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")

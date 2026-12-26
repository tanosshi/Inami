package com.tanos.inami.playback.controller

import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.Song
import kotlin.random.Random

private const val SONGS_PER_ARTIST = 2

/**
 * Picks up to [limit] of [candidates] to follow [heard]: mostly songs that share an artist or genre with it, filled up
 * at random. No artist comes up more than twice unless there is nothing else.
 */
internal fun pickLibrarySongs(
    candidates: List<Song>,
    heard: List<Song>,
    limit: Int,
    random: Random = Random.Default,
): List<Song> {
    if (limit <= 0 || candidates.isEmpty()) return emptyList()
    val heardIds = heard.mapTo(HashSet(heard.size), Song::id)
    val artists = heard.mapTo(HashSet()) { it.artistKey }
    val genres = heard.flatMapTo(HashSet()) { song -> song.genres.map(String::lowercase) }
    val ranked = candidates.asSequence()
        .filter { it.id !in heardIds }
        .distinctBy { it.id }
        .map { song ->
            val closeness = (if (song.artistKey in artists) 1 else 0) +
                (if (song.genres.any { it.lowercase() in genres }) 1 else 0)
            song to closeness + random.nextDouble(2.0)
        }
        .sortedByDescending { it.second }
        .map { it.first }
        .toList()
    val perArtist = HashMap<String, Int>()
    val (spread, rest) = ranked.partition { song -> perArtist.merge(song.artistKey, 1, Int::plus)!! <= SONGS_PER_ARTIST }
    return (spread + rest).take(limit)
}

private val Song.artistKey: String get() = ArtistCredit.primary(artist).trim().lowercase()

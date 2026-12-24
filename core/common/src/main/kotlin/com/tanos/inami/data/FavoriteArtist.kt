package com.tanos.inami.data

import com.tanos.inami.common.TrackMatching

/** A liked artist, known by name so one who is only online can be liked too. */
data class FavoriteArtist(val name: String, val imageUrl: String? = null) {
    val key: String = favoriteArtistKey(name)
}

/** The same for every spelling of one artist: case, accents, spacing and punctuation don't matter. */
fun favoriteArtistKey(name: String): String {
    val normalized = TrackMatching.normalize(name)
    return normalized.filter(Char::isLetterOrDigit).ifEmpty { normalized }
}

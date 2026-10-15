package com.tanos.inami.data.internal

import com.tanos.inami.data.scan.duplicateArtistKey
import com.tanos.inami.model.Artist

internal object ArtistMerging {

    fun merge(artists: List<Artist>): List<Artist> {
        if (artists.size < 2) return artists
        val groups = artists.groupBy { duplicateArtistKey(it.name) }
        if (groups.size == artists.size) return artists
        val replacement = HashMap<Long, Artist>()
        val absorbed = HashSet<Long>()
        groups.values.filter { it.size > 1 && duplicateArtistKey(it.first().name) !in UnmergeableKeys }.forEach { group ->
            val keeper = group.maxWith(
                compareBy<Artist> { it.trackCount }
                    .thenBy { it.isEnriched() }
                    .thenBy { it.name.length <= group.minOf { other -> other.name.length } }
                    .thenBy { -it.id },
            )
            replacement[keeper.id] = keeper.copy(
                imageUri = keeper.imageUri ?: group.firstNotNullOfOrNull { it.imageUri },
                mbid = keeper.mbid ?: group.firstNotNullOfOrNull { it.mbid },
                country = keeper.country ?: group.firstNotNullOfOrNull { it.country },
                trackCount = group.sumOf { it.trackCount },
                albumCount = group.sumOf { it.albumCount },
                mergedIds = group.map(Artist::id),
            )
            group.forEach { if (it.id != keeper.id) absorbed += it.id }
        }
        return artists.mapNotNull { artist -> if (artist.id in absorbed) null else replacement[artist.id] ?: artist }
    }

    fun memberIds(artistId: Long, merged: List<Artist>): List<Long> =
        merged.firstOrNull { it.id == artistId || artistId in it.mergedIds }?.mergedIds?.takeIf { it.isNotEmpty() }
            ?: listOf(artistId)

    fun canonical(artistId: Long, merged: List<Artist>): Artist? =
        merged.firstOrNull { it.id == artistId || artistId in it.mergedIds }

    private fun Artist.isEnriched(): Boolean = !mbid.isNullOrBlank() || !country.isNullOrBlank()

    /** Missing tags group unrelated songs; they must never pull artists together. */
    private val UnmergeableKeys = setOf("unknown artist", "unknown", "")
}

package com.tanos.inami.data.internal

import com.tanos.inami.model.Album
import com.tanos.inami.model.ArtistCredit
import java.util.Locale

/**
 * Albums are indexed per (title, track artist), so one release whose tracks credit different artists
 * shows up several times. Entries with the same title are folded together when they are evidently the
 * same release: their artist credits overlap, or they share artwork or release year.
 *
 * The merged album is credited to:
 * - the lead artist of a multi-artist credit when any entry has one ("abc1, def2" -> "abc1");
 * - otherwise the entry artist with the most songs in the whole library.
 */
internal object AlbumMerging {

    fun merge(albums: List<Album>, artistSongCounts: Map<String, Int>, artistIdsByName: Map<String, Long>): List<Album> {
        if (albums.size < 2) return albums
        val byTitle = albums.groupBy { it.name.titleKey() }
        if (byTitle.size == albums.size) return albums

        val replacement = HashMap<Long, Album>()
        val absorbed = HashSet<Long>()
        byTitle.filter { (title, entries) -> entries.size > 1 && title !in UnmergeableTitles }.values.forEach { sameTitle ->
            clusters(sameTitle).filter { it.size > 1 }.forEach { cluster ->
                val merged = mergeCluster(cluster, artistSongCounts, artistIdsByName)
                replacement[merged.id] = merged
                cluster.forEach { if (it.id != merged.id) absorbed += it.id }
            }
        }
        if (replacement.isEmpty()) return albums
        return albums.mapNotNull { album ->
            when (album.id) {
                in absorbed -> null
                else -> replacement[album.id] ?: album
            }
        }
    }

    fun memberIds(albumId: Long, merged: List<Album>): List<Long> =
        merged.firstOrNull { it.matchesId(albumId) }?.mergedIds?.takeIf { it.isNotEmpty() } ?: listOf(albumId)

    private fun clusters(sameTitle: List<Album>): List<List<Album>> {
        val parent = IntArray(sameTitle.size) { it }
        fun find(index: Int): Int {
            var current = index
            while (parent[current] != current) {
                parent[current] = parent[parent[current]]
                current = parent[current]
            }
            return current
        }
        val credits = sameTitle.map { album -> album.artistName.creditKeys() }
        for (i in sameTitle.indices) {
            for (j in i + 1 until sameTitle.size) {
                if (sameRelease(sameTitle[i], sameTitle[j], credits[i], credits[j])) {
                    parent[find(i)] = find(j)
                }
            }
        }
        return sameTitle.indices.groupBy(::find).values.map { indices -> indices.map(sameTitle::get) }
    }

    private fun sameRelease(a: Album, b: Album, creditsA: Set<String>, creditsB: Set<String>): Boolean =
        creditsA.any(creditsB::contains) ||
            (!a.artworkUri.isNullOrBlank() && a.artworkUri == b.artworkUri) ||
            ((a.year ?: 0) > 0 && a.year == b.year)

    private fun mergeCluster(
        cluster: List<Album>,
        artistSongCounts: Map<String, Int>,
        artistIdsByName: Map<String, Long>,
    ): Album {
        val multiCredit = cluster.filter { ArtistCredit.split(it.artistName).size > 1 }
        val canonicalArtist = if (multiCredit.isNotEmpty()) {
            ArtistCredit.primary(multiCredit.maxWith(compareBy<Album> { it.trackCount }.thenBy { -it.id }).artistName)
        } else {
            cluster.maxWith(
                compareBy<Album> { artistSongCounts[it.artistName.lowercase(Locale.ROOT)] ?: 0 }
                    .thenBy { it.trackCount }
                    .thenBy { -it.id },
            ).artistName
        }
        val canonicalKey = canonicalArtist.lowercase(Locale.ROOT)
        val base = cluster.firstOrNull { it.artistName.trim().lowercase(Locale.ROOT) == canonicalKey }
            ?: cluster.maxWith(compareBy<Album> { it.trackCount }.thenBy { -it.id })
        val artistId = if (base.artistName.trim().lowercase(Locale.ROOT) == canonicalKey) {
            base.artistId
        } else {
            artistIdsByName[canonicalKey] ?: base.artistId
        }
        return base.copy(
            artistId = artistId,
            artistName = canonicalArtist.trim(),
            year = base.year ?: cluster.firstNotNullOfOrNull { it.year },
            artworkUri = base.artworkUri ?: cluster.firstNotNullOfOrNull { it.artworkUri },
            trackCount = cluster.sumOf { it.trackCount },
            mergedIds = cluster.map(Album::id),
        )
    }

    /** Placeholders for missing tags group unrelated songs; they must never pull artists together. */
    private val UnmergeableTitles = setOf("unknown album", "<unknown>", "")

    private fun String.titleKey(): String = trim().lowercase(Locale.ROOT)

    private fun String.creditKeys(): Set<String> =
        ArtistCredit.split(this).mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
}

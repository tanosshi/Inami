package com.tanos.inami.feature.shell

import com.tanos.inami.model.Song

internal const val ARTIST_PAGE_SIZE = 5

internal fun List<Song>.rankedArtistSongs(favoriteSongIds: Set<Long>): List<Song> =
    sortedWith(
        compareByDescending<Song> { it.id in favoriteSongIds }
            .thenBy { it.album.lowercase() }
            .thenBy { it.discNumber }
            .thenBy { it.trackNumber.takeIf { track -> track > 0 } ?: Int.MAX_VALUE }
            .thenBy { it.title.lowercase() }
            .thenBy { it.id },
    )

internal fun List<Song>.artistSongPages(
    favoriteSongIds: Set<Long>,
    pageSize: Int = ARTIST_PAGE_SIZE,
): List<List<Song>> =
    rankedArtistSongs(favoriteSongIds).chunked(pageSize.coerceAtLeast(1))

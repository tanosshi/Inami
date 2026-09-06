package com.tanos.inami.data

import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.model.Song

/** One merge policy for enriched file tags on both platforms. */
fun enrichedTagEditRequest(
    song: Song,
    metadata: MetadataResult?,
    artworkPath: String?,
): TagEditRequest = TagEditRequest(
    songId = song.id,
    newTitle = metadata?.title?.takeIf(String::isNotBlank) ?: song.title,
    newArtist = metadata?.artist?.takeIf(String::isNotBlank) ?: song.artist,
    newAlbum = metadata?.album?.takeIf(String::isNotBlank) ?: song.album,
    newGenre = metadata?.genres?.takeIf(List<String>::isNotEmpty)?.joinToString(", ")
        ?: song.genres.takeIf(List<String>::isNotEmpty)?.joinToString(", "),
    newYear = metadata?.releaseDate?.take(4)?.toIntOrNull()?.takeIf { it > 0 }
        ?: song.year.takeIf { it > 0 },
    newTrackNumber = song.trackNumber.takeIf { it > 0 },
    newLyrics = metadata?.lyrics?.takeIf(String::isNotBlank),
    newArtworkPath = artworkPath,
)

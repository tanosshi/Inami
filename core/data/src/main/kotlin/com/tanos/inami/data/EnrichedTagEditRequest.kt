package com.tanos.inami.data

import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.model.Song

/**
 * What Inami writes into the file of [song]. The track number stays out: the library only knows "3" where the file may
 * say "3/12".
 */
fun enrichedTagEditRequest(
    song: Song,
    metadata: MetadataResult?,
    artworkPath: String?,
    fields: Set<FileInfoField> = FileInfoField.entries.toSet(),
    keepOldInfo: Boolean = false,
): TagEditRequest {
    val names = FileInfoField.NAMES in fields
    return TagEditRequest(
        songId = song.id,
        newTitle = (metadata?.title.known() ?: song.title.known()).takeIf { names },
        newArtist = (metadata?.artist.known() ?: song.artist.known()).takeIf { names },
        newAlbum = (metadata?.album.known() ?: song.album.known()).takeIf { names },
        newGenre = (metadata?.genres.orEmpty().ifEmpty { song.genres })
            .joinToString(", ")
            .takeIf { it.isNotBlank() && FileInfoField.GENRES in fields },
        newYear = (metadata?.releaseDate?.take(4)?.toIntOrNull()?.takeIf { it > 0 } ?: song.year.takeIf { it > 0 })
            .takeIf { FileInfoField.YEAR in fields },
        newLyrics = metadata?.lyrics?.takeIf { it.isNotBlank() && FileInfoField.LYRICS in fields },
        newArtworkPath = artworkPath.takeIf { FileInfoField.COVER in fields },
        keepOldInfo = keepOldInfo,
    )
}

/** The library's stand-ins for missing names have no place in a file. */
private fun String?.known(): String? = this?.trim()?.takeIf { it.isNotEmpty() && it.lowercase() !in STAND_INS }

private val STAND_INS = setOf("unknown", "<unknown>", "unknown artist", "unknown album")

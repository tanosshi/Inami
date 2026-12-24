package com.tanos.inami.data

import com.tanos.inami.model.EditedField

data class TagEditRequest(
    val songId: Long,
    val newTitle: String? = null,
    val newArtist: String? = null,
    val newAlbum: String? = null,
    val newGenre: String? = null,
    val newYear: Int? = null,
    val newTrackNumber: Int? = null,
    val newLyrics: String? = null,
    val newArtworkPath: String? = null,
    /** A hand edit: replaces the song's genres and adopts [newArtworkPath] as its library cover. */
    val userEdit: Boolean = false,
    /** Fields the person changed by typing, as opposed to values a lookup filled in. */
    val typedFields: Set<EditedField> = emptySet(),
    /** Remembers what the file holds now, so it can be put back. */
    val keepOldInfo: Boolean = false,
)

fun String.isOnlineMediaUri(): Boolean =
    startsWith("https://", ignoreCase = true) || startsWith("http://", ignoreCase = true) ||
        com.tanos.inami.common.LibraryStreams.isStream(this)

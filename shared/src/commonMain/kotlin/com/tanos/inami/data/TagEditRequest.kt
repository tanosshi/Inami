package com.tanos.inami.data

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
)

fun String.isOnlineMediaUri(): Boolean =
    startsWith("https://", ignoreCase = true) || startsWith("http://", ignoreCase = true)

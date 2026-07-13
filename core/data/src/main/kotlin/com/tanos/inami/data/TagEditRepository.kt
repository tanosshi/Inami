package com.tanos.inami.data

interface TagEditRepository {
    suspend fun write(request: TagEditRequest): TagWriteResult
}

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

/** Outcome of a tag write-back; [NeedsSafGrant] tells the UI to re-request a writable SAF tree. */
sealed interface TagWriteResult {
    data object Success : TagWriteResult
    data class NeedsSafGrant(val suggestedTreeHint: String?) : TagWriteResult
    data class Failed(val reason: String) : TagWriteResult
}

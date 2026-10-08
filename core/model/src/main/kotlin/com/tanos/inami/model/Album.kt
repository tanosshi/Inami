package com.tanos.inami.model

data class Album(
    val id: Long,
    val name: String,
    val artistId: Long?,
    val artistName: String,
    val year: Int? = null,
    val artworkUri: String? = null,
    val trackCount: Int = 0,
    val mergedIds: List<Long> = emptyList(),
) {
    fun matchesId(albumId: Long): Boolean = id == albumId || albumId in mergedIds
}

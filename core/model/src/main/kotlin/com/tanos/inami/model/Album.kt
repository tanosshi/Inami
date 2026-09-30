package com.tanos.inami.model

data class Album(
    val id: Long,
    val name: String,
    val artistId: Long?,
    val artistName: String,
    val year: Int? = null,
    val artworkUri: String? = null,
    val trackCount: Int = 0,
)

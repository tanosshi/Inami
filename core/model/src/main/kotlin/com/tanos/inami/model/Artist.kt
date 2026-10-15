package com.tanos.inami.model

data class Artist(
    val id: Long,
    val name: String,
    val mbid: String? = null,
    val country: String? = null,
    val albumCount: Int = 0,
    val trackCount: Int = 0,
    val imageUri: String? = null,
    val mergedIds: List<Long> = emptyList(),
)

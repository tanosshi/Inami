package com.tanos.inami.model

data class SongListItem(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkUri: String?,
    val year: Int = 0,
    val trackNumber: Int = 0,
    val sizeBytes: Long = 0L,
    val dateAddedSec: Long = 0L,
    val playCount: Int = 0,
    val lastPlayedSec: Long? = null,
)

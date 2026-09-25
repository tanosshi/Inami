package com.tanos.inami.database

data class SongFolderCountRow(val folderUri: String, val songCount: Int)

data class SongListRow(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkUri: String?,
    val mediaUri: String,
    val year: Int,
    val trackNumber: Int,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val playCount: Int,
    val lastPlayedSec: Long?,
)

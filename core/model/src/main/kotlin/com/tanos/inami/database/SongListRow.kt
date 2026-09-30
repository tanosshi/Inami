package com.tanos.inami.database

data class SongFolderCountRow(val folderUri: String, val songCount: Int)

/** Where a song's file lives, for platforms that resolve folders outside SQL (Android MediaStore and SAF). */
data class SongFolderSourceRow(val id: Long, val mediaUri: String, val isSafSourced: Boolean)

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

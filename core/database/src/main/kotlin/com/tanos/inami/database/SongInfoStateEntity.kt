package com.tanos.inami.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/**
 * What the last lookup of one kind of info (covers, lyrics, ...) gave for one song. No row means it was never looked
 * up. There is no foreign key: a rescan replaces song rows, and a cascade would forget every result.
 */
@Entity(
    tableName = "song_info_state",
    primaryKeys = ["songId", "kind"],
    indices = [Index("kind", "state")],
)
data class SongInfoStateEntity(
    val songId: Long,
    val kind: String,
    val state: String,
    @ColumnInfo(defaultValue = "0") val lastTriedAtEpochMs: Long = 0L,
    val error: String? = null,
) {
    companion object {
        const val FOUND = "FOUND"
        const val NOT_FOUND = "NOT_FOUND"
        const val FAILED = "FAILED"
    }
}

/** State codes the queries of [SongInfoDao] return for each kind. */
object SongInfoCode {
    const val UNKNOWN = 0
    const val FOUND = 1
    const val NOT_FOUND = 2
    const val FAILED = 3
}

data class SongInfoCodes(
    val covers: Int,
    val lyrics: Int,
    val tags: Int,
    val artistPhotos: Int,
    val comments: Int,
)

data class SongInfoTries(
    val coversAt: Long,
    val lyricsAt: Long,
    val tagsAt: Long,
    val artistPhotosAt: Long,
    val commentsAt: Long,
)

data class SongInfoRow(
    val songId: Long,
    val mediaUri: String,
    /** No enrichment has finished for this song yet. */
    val isNew: Boolean,
    @androidx.room.Embedded val codes: SongInfoCodes,
    @androidx.room.Embedded val tries: SongInfoTries,
)

/** How many songs share one combination of states. */
data class SongInfoGroupRow(
    val songs: Int,
    @androidx.room.Embedded val codes: SongInfoCodes,
)

data class SongInfoMissRow(
    @androidx.room.Embedded val song: SongEntity,
    @androidx.room.Embedded(prefix = "info_") val codes: SongInfoCodes,
)

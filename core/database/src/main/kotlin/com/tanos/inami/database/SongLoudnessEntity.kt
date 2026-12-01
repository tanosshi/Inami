package com.tanos.inami.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Loudness measured once per song, so a queue can be ordered without decoding anything mid-session. */
@Entity(tableName = "song_loudness")
data class SongLoudnessEntity(
    @PrimaryKey val songId: Long,
    val lufs: Double,
    val measuredAtEpochMs: Long,
)

data class MediaTargetRow(
    val songId: Long,
    val mediaUri: String,
    val durationMs: Long,
)

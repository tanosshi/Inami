package com.tanos.inami.database

import androidx.room.Entity
import androidx.room.PrimaryKey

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

data class SongAnalysisRow(
    val songId: Long,
    val bpm: Double,
    val confidence: Double,
    val impact: Double?,
    val brightness: Double?,
    val density: Double?,
    val introLevels: ByteArray?,
    val outroLevels: ByteArray?,
    val beatAnchors: ByteArray?,
    val analysisVersion: Int,
    val loudness: Double?,
    val durationMs: Long,
)

/** One row per genre of a song, or a single one without a genre. */
data class SongTagRow(val songId: Long, val genre: String?, val year: Int?)

data class SongSignalRow(
    val songId: Long,
    val bpm: Double,
    val confidence: Double,
    val impact: Double?,
    val brightness: Double?,
    val density: Double?,
    val loudness: Double?,
    val artist: String = "",
)

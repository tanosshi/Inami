package com.tanos.inami.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Tempo measured once per song. Loudness alone cannot tell a fast track from a slow one at the
 * same level, so the queue also needs how quick the song actually moves.
 */
@Entity(tableName = "song_tempo")
data class SongTempoEntity(
    @PrimaryKey val songId: Long,
    val bpm: Double,
    val confidence: Double,
    val measuredAtEpochMs: Long,
    val impact: Double? = null,
    val brightness: Double? = null,
    val density: Double? = null,
    // A SQL default keeps the added columns identical between a migrated database and a fresh one.
    @ColumnInfo(defaultValue = "0") val analysisVersion: Int = 0,
    @ColumnInfo(defaultValue = "0") val analysisAttempts: Int = 0,
)

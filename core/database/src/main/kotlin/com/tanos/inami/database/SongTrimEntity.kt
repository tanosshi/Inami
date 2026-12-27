package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

/** The part of a song that plays every time. The id also covers online songs, so it doesn't point into `songs`. */
@Entity(tableName = "song_trims")
data class SongTrimEntity(
    @PrimaryKey val songId: Long,
    val startMs: Long,
    val endMs: Long,
    val durationMs: Long,
    val savedAtSec: Long,
)

@Dao
interface SongTrimDao {
    @Query("SELECT * FROM song_trims")
    suspend fun all(): List<SongTrimEntity>

    @Upsert
    suspend fun upsert(trims: List<SongTrimEntity>)

    @Query("DELETE FROM song_trims WHERE songId = :songId")
    suspend fun delete(songId: Long)
}

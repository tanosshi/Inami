package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

/** The YouTube recording a Spotify song plays from. [sourceUrl] is null when a search found none. */
@Entity(tableName = "spotify_song_matches")
data class SpotifySongMatchEntity(
    @PrimaryKey val spotifyUri: String,
    val sourceId: String?,
    val sourceUrl: String?,
    val checkedAtSec: Long,
)

@Dao
interface SpotifySongMatchDao {
    @Query("SELECT * FROM spotify_song_matches WHERE spotifyUri = :spotifyUri")
    suspend fun get(spotifyUri: String): SpotifySongMatchEntity?

    @Upsert
    suspend fun upsert(match: SpotifySongMatchEntity)
}

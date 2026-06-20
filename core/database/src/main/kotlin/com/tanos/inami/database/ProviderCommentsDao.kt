package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

@Dao
interface ProviderCommentsDao {
    @Query("SELECT * FROM provider_comments WHERE songId = :songId")
    suspend fun getForSong(songId: Long): List<ProviderCommentsEntity>

    @Upsert
    suspend fun upsertAll(entities: List<ProviderCommentsEntity>)

    @Query("DELETE FROM provider_comments WHERE songId = :songId")
    suspend fun deleteForSong(songId: Long)

    @Transaction
    suspend fun replaceForSong(songId: Long, entities: List<ProviderCommentsEntity>) {
        deleteForSong(songId)
        upsertAll(entities)
    }
}

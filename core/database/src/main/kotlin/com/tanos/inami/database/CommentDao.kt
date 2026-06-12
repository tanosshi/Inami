package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CommentDao {
    @Query("SELECT * FROM comments WHERE trackId = :trackId ORDER BY positionMs ASC")
    fun commentsForTrack(trackId: Long): Flow<List<CommentEntity>>

    @Insert
    suspend fun insert(comment: CommentEntity): Long

    @Query("DELETE FROM comments WHERE id = :commentId")
    suspend fun delete(commentId: Long)

    @Query("SELECT * FROM comments WHERE synced = 0")
    suspend fun unsynced(): List<CommentEntity>

    @Query("UPDATE comments SET synced = 1, remoteId = :remoteId WHERE id = :id")
    suspend fun markSynced(id: Long, remoteId: String)
}

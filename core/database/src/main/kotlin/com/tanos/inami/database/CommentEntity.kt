package com.tanos.inami.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "comments", indices = [Index("trackId"), Index("positionMs")])
data class CommentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val positionMs: Long,
    val body: String,
    val author: String,
    val createdAtSec: Long,
    val remoteId: String? = null,
    val synced: Boolean = false,
)

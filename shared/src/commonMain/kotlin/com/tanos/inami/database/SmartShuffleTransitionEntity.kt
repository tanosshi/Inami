package com.tanos.inami.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "smart_shuffle_transitions",
    primaryKeys = ["fromSongId", "toSongId"],
    indices = [
        Index("toSongId"),
        Index("lastObservedAt"),
    ],
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["fromSongId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["toSongId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SmartShuffleTransitionEntity(
    val fromSongId: Long,
    val toSongId: Long,
    val completedTransitions: Int = 0,
    val manualQueueTransitions: Int = 0,
    val earlySkipTransitions: Int = 0,
    val lastObservedAt: Long,
)

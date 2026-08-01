package com.tanos.inami.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "play_events",
    indices = [
        Index("songId"),
        Index("playedAtSec"),
        Index(value = ["songId", "playedAtSec", "completed"]),
    ],
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class PlayEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: Long,
    val playedAtSec: Long,
    val msPlayed: Long,
    val completed: Boolean,
)

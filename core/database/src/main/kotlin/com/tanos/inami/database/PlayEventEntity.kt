package com.tanos.inami.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * One listen. Plays outlive their song: deleting a song keeps its history, described by [title], [artist] and
 * [durationMs], so forgotten favourites that left the library can still come back. Song ids are never reused.
 * Streamed plays are recorded the same way, under a negative id that never matches a library row.
 */
@Entity(
    tableName = "play_events",
    indices = [
        Index("songId"),
        Index("playedAtSec"),
        Index(value = ["songId", "playedAtSec", "completed"]),
    ],
)
@Serializable
data class PlayEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: Long,
    val playedAtSec: Long,
    val msPlayed: Long,
    val completed: Boolean,
    val title: String? = null,
    val artist: String? = null,
    val durationMs: Long? = null,
    /** Where a streamed song played from; streamed songs have no library row and use a negative [songId]. */
    val sourceUrl: String? = null,
)

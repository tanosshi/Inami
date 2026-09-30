package com.tanos.inami.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "lyrics_search_index",
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("word"),
        Index("songId"),
    ],
)
data class LyricsSearchIndexEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val word: String,
    val songId: Long,
    val lineNumber: Int,
    val lineText: String,
)

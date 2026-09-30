package com.tanos.inami.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * Per-song record that a song has been processed by the lyrics indexer, INCLUDING songs that
 * turned out to have no lyrics ([hasLyrics] = false). Presence here is the "already processed"
 * marker used to skip re-resolving lyricless songs on every launch — the `lyrics_search_index`
 * table alone can't represent "processed but empty" since lyricless songs produce no rows.
 *
 * [primaryLanguage] / [secondaryLanguage] are ISO 639-1 codes for the top two lyric languages
 * detected when the index was built (null when unknown or lyricless).
 */
@Entity(
    tableName = "lyrics_index_state",
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class LyricsIndexStateEntity(
    @PrimaryKey val songId: Long,
    val hasLyrics: Boolean,
    val indexedAtMs: Long,
    val primaryLanguage: String? = null,
    val secondaryLanguage: String? = null,
)

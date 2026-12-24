package com.tanos.inami.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

// The index answers "which songs are enriched" without reading rows that carry whole lyrics and comment lists.
@Entity(tableName = "metadata_cache", indices = [Index("enriched")])
@Serializable
data class MetadataCacheEntity(
    @PrimaryKey val songId: Long,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val artworkUrl: String? = null,
    val lyrics: String? = null,
    val releaseDate: String? = null,
    val genres: String = "",
    val artistMbid: String? = null,
    val artistCountry: String? = null,
    val sources: String = "",
    val fetchedAtEpochMs: Long = 0L,
    val enriched: Boolean = true,
    val listeners: Long? = null,
    val popularity: Double? = null,
    val trackSmallInfo: String? = null,
    val trackBigInfo: String? = null,
    val artistImageUrl: String? = null,
    val artistImageSource: String? = null,
    val wikidataId: String? = null,
    val tumblrUrl: String? = null,
    val bandcampUrl: String? = null,
    val notes: String = "",
    val commentsJson: String? = null,
    val translatedCommentsJson: String? = null,
    val translatedCommentsLang: String? = null,
    val normalTrackDurationMs: Long? = null,
    val lyricsOrigin: String? = null,
    /** Translated lyrics as LRC/plain text (timestamps mirror [lyrics]); null = not translated. */
    val translatedLyrics: String? = null,
    /** ISO-639-1 language [translatedLyrics] is in. */
    val translatedLang: String? = null,
    /** TranslationProvider enum name that produced [translatedLyrics]. */
    val translationProvider: String? = null,
    val lyricsMissAtEpochMs: Long? = null,
    val lyricsMissSignature: String? = null,
    /** Name of the online source [lyrics] came from, shown as the lyrics credit; null for local or unknown. */
    val lyricsProvider: String? = null,
    /** [com.tanos.inami.model.EditedField] names a person typed themselves, comma separated; lookups never replace those. */
    @ColumnInfo(defaultValue = "") val editedFields: String = "",
)

data class MetadataWithSong(
    @androidx.room.Embedded val metadata: MetadataCacheEntity,
    @androidx.room.Embedded(prefix = "s_") val song: SongEntity,
)

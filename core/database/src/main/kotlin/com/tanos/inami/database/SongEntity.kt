package com.tanos.inami.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "songs",
    indices = [
        Index(value = ["mediaUri"], unique = true),
        Index("albumId"),
        Index("artistId"),
        Index(value = ["dateModifiedSec", "sizeBytes"]),
        Index(value = ["isDeleted", "isUnavailable", "sortTitle"]),
    ],
    foreignKeys = [
        ForeignKey(
            entity = AlbumEntity::class,
            parentColumns = ["id"],
            childColumns = ["albumId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = ArtistEntity::class,
            parentColumns = ["id"],
            childColumns = ["artistId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
)
data class SongEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** MediaStore `content://` URI OR a SAF tree document URI. Unique natural key. */
    val mediaUri: String,
    /** true => the source is a writable SAF document (required by the tag editor on scoped storage). */
    val isSafSourced: Boolean = false,
    val displayName: String,
    val title: String,
    @ColumnInfo(collate = ColumnInfo.NOCASE, defaultValue = "''")
    val sortTitle: String = title,
    val artist: String,
    val album: String,
    val artistId: Long? = null,
    val albumId: Long? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val durationMs: Long,
    val year: Int? = null,
    val mimeType: String = "",
    val sizeBytes: Long = 0,
    val dateAddedSec: Long = 0,
    val dateModifiedSec: Long = 0,
    val sampleRate: Int? = null,
    val bitrate: Int? = null,
    val artworkUri: String? = null,
    val trackGainDb: Double? = null,
    val albumGainDb: Double? = null,
    val isDeleted: Boolean = false,
    val dateDeletedSec: Long? = null,
    /** Source temporarily inaccessible (e.g. media permission revoked) — NOT recycle-bin state. */
    val isUnavailable: Boolean = false,
    /** Set when this row was hidden as a duplicate of the referenced song (never in the bin). */
    val duplicateOfId: Long? = null,
)

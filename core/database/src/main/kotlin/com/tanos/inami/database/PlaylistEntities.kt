package com.tanos.inami.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Embedded
import androidx.room.Relation

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAtSec: Long,
    val isSmart: Boolean = false,
)

@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlistId", "songId"],
    indices = [Index("songId"), Index(value = ["playlistId", "position"])],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class PlaylistSongEntity(
    val playlistId: Long,
    val songId: Long,
    val position: Int,
)

@Entity(
    tableName = "playlist_import_logs",
    indices = [Index(value = ["playlistId"], unique = true)],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class PlaylistImportLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val sourceName: String,
    val importedAtSec: Long,
)

@Entity(
    tableName = "playlist_import_items",
    indices = [Index("importLogId")],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistImportLogEntity::class,
            parentColumns = ["id"],
            childColumns = ["importLogId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class PlaylistImportItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val importLogId: Long,
    val sourceEntry: String,
    val matchedSongId: Long?,
    val matchedTitle: String?,
    val matchedArtist: String?,
    val matchScore: Double?,
    val position: Int,
)

data class PlaylistImportLogWithItems(
    @Embedded val log: PlaylistImportLogEntity,
    @Relation(parentColumn = "id", entityColumn = "importLogId")
    val items: List<PlaylistImportItemEntity>,
)

@Entity(tableName = "smart_playlists")
data class SmartPlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val ruleSetJson: String,
    val limit: Int? = null,
    val sortJson: String? = null,
)

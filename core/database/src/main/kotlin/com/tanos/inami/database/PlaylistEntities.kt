package com.tanos.inami.database

import androidx.room.Entity
import androidx.room.ColumnInfo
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
    val customArtworkUri: String? = null,
)

/** How often a playlist was opened; its own table so counting an open doesn't invalidate every playlist observer. */
@Entity(
    tableName = "playlist_opens",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class PlaylistOpenEntity(
    @PrimaryKey val playlistId: Long,
    val openCount: Int,
    val lastOpenedAtSec: Long,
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
    @ColumnInfo(defaultValue = "0") val addedAtSec: Long = 0,
)

data class PlaylistSummaryRow(
    val id: Long,
    val name: String,
    val createdAtSec: Long,
    val isSmart: Boolean,
    val customArtworkUri: String?,
    val trackCount: Int,
    val artworkUris: String?,
)

data class PlaylistItemCountRow(
    val playlistId: Long,
    val count: Int,
)

data class PlaylistMemberArtworkRow(
    val playlistId: Long,
    val artworkUri: String?,
    val artist: String? = null,
)

@Entity(
    tableName = "cross_sync_playlist_links",
    primaryKeys = ["localPlaylistId", "provider"],
    indices = [Index(value = ["provider", "remotePlaylistId"], unique = true)],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["localPlaylistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class CrossSyncPlaylistLinkEntity(
    val localPlaylistId: Long,
    val provider: String,
    val remotePlaylistId: String,
    val createdAtSec: Long,
    val lastSyncedAtSec: Long? = null,
    val primarySource: String,
    val missingTrackPolicy: String,
    @ColumnInfo(defaultValue = "0") val autoLinked: Boolean = false,
    /** Which auto-download switch owns this link; switching it off restores the fields below or deletes the copy. */
    val autoDownloadOwner: String? = null,
    @ColumnInfo(defaultValue = "0") val autoDownloadCreatedPlaylist: Boolean = false,
    val restorePrimarySource: String? = null,
    val restoreMissingTrackPolicy: String? = null,
    @ColumnInfo(defaultValue = "0") val restoreAutoLinked: Boolean = false,
    /** The online playlist can't be edited from this account, so changes only ever come down. */
    @ColumnInfo(defaultValue = "0") val followOnly: Boolean = false,
    /** The playlist came from YouTube Music, so this phone shows that playlist instead of pairing two of them. */
    @ColumnInfo(defaultValue = "0") val onlineOrigin: Boolean = false,
    /** When the user last changed the order or the name here, until YouTube Music has it; 0 when it does. */
    @ColumnInfo(defaultValue = "0") val orderChangedAtMs: Long = 0,
    @ColumnInfo(defaultValue = "0") val nameChangedAtMs: Long = 0,
)

/** Every way a playlist can have come from YouTube Music, also one that was only opened so far. */
val CrossSyncPlaylistLinkEntity.cameFromOnline: Boolean
    get() = onlineOrigin || autoLinked || autoDownloadCreatedPlaylist || restoreAutoLinked

/** A playlist the user took from YouTube Music as a local copy, so the online one isn't listed next to it. */
@Entity(
    tableName = "online_playlist_copies",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["localPlaylistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class OnlinePlaylistCopyEntity(
    @PrimaryKey val localPlaylistId: Long,
    val remotePlaylistId: String,
)

@Entity(
    tableName = "cross_sync_remote_items",
    primaryKeys = ["provider", "remotePlaylistId", "remoteTrackId"],
    indices = [Index(value = ["provider", "remotePlaylistId", "position"])],
)
data class CrossSyncRemoteItemEntity(
    val provider: String,
    val remotePlaylistId: String,
    val remoteTrackId: String,
    val position: Int,
    val addedAtSec: Long,
    val sourceUrl: String,
    val title: String,
    val artist: String?,
    val durationMs: Long,
    val thumbnailUrl: String?,
    /** The library song that plays in this row's place while its file is there; the row stays and takes over again. */
    val localSongId: Long? = null,
)

@Entity(
    tableName = "cross_sync_pending_downloads",
    primaryKeys = ["playlistId", "remoteTrackId"],
    indices = [
        Index(value = ["downloadId"], unique = true),
        Index(value = ["playlistId", "position"]),
    ],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class CrossSyncPendingDownloadEntity(
    val playlistId: Long,
    val remoteTrackId: String,
    val downloadId: String,
    val position: Int,
    val createdAtSec: Long,
    val terminalState: String? = null,
    val errorReason: String? = null,
    val replacementJson: String? = null,
)

/** A change made on this phone that the linked online playlist does not have yet, or one that needs the user. */
@Entity(
    tableName = "cross_sync_outgoing",
    primaryKeys = ["playlistId", "itemKey"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class CrossSyncOutgoingEntity(
    val playlistId: Long,
    /** `song:<library id>` or `video:<remote track id>`. */
    val itemKey: String,
    val songId: Long? = null,
    val remoteTrackId: String? = null,
    val kind: String,
    val title: String,
    val artist: String? = null,
    val errorReason: String? = null,
    val createdAtSec: Long,
)

enum class OutgoingKind {
    ADD,

    /** Adding failed; the next sync or a retry tries again. */
    ADD_FAILED,

    NO_MATCH,

    REMOVE,

    /** Taken out of the online playlist elsewhere; the user decides whether it goes here too. */
    REMOVED_ONLINE,

    KEPT_LOCAL,

    /** Left out here although the online playlist, which this account can't edit, still has it. */
    HIDDEN,
}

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

/** The library playlist a public Spotify playlist was matched into, so opening the link again reuses it. */
@Entity(
    tableName = "spotify_playlist_links",
    indices = [Index(value = ["localPlaylistId"], unique = true)],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["localPlaylistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SpotifyPlaylistLinkEntity(
    @PrimaryKey val spotifyPlaylistId: String,
    val localPlaylistId: Long,
    val owner: String?,
    val totalSongs: Int,
    val matchedSongs: Int,
    /** Newline-separated Spotify track URIs already matched, so a refresh only searches for new songs. */
    val matchedTrackUris: String,
    val syncedAtSec: Long,
)

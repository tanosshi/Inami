package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.AppSettings
import kotlinx.serialization.Serializable

interface SyncRepository {
    suspend fun exportPlaylistM3u(playlistId: Long, destDocumentUri: String): InamiResult<Unit>

    suspend fun importPlaylistM3u(srcDocumentUri: String, playlistName: String): InamiResult<Long>

    suspend fun exportBackup(
        destDocumentUri: String,
        includeSettings: Boolean = true,
        includePlaylists: Boolean = true,
        includeStats: Boolean = true,
        includeMetadata: Boolean = false,
    ): InamiResult<Unit>

    suspend fun importBackup(srcDocumentUri: String): InamiResult<BackupResult>
}

@Serializable
data class BackupResult(
    val playlistsRestored: Int = 0,
    val settingsRestored: Boolean = false,
    val statsRestored: Int = 0,
    val metadataRestored: Int = 0,
)

@Serializable
data class LibraryBackup(
    val schemaVersion: Int = SCHEMA_VERSION,
    val exportedAtSec: Long,
    val settings: AppSettings? = null,
    val playlists: List<BackupPlaylist>? = null,
    val smartPlaylists: List<BackupSmartPlaylist>? = null,
    val playStats: List<BackupPlayStat>? = null,
    val metadata: List<BackupMetadata>? = null,
) {
    companion object {
        const val SCHEMA_VERSION = 2
    }
}

@Serializable
data class BackupPlaylist(val name: String, val songPaths: List<String>)

@Serializable
data class BackupSmartPlaylist(val name: String, val ruleSetJson: String)

@Serializable
data class BackupPlayStat(val songPath: String, val playCount: Int, val lastPlayedSec: Long)

@Serializable
data class BackupMetadata(
    val mediaUri: String,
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
    val enriched: Boolean = true,
)

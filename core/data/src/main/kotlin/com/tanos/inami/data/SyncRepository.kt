package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import kotlinx.serialization.Serializable

interface SyncRepository {
    suspend fun exportPlaylistM3u(playlistId: Long, destDocumentUri: String): InamiResult<Unit>

    suspend fun importPlaylistM3u(srcDocumentUri: String, playlistName: String): InamiResult<Long>

    suspend fun exportBackup(destDocumentUri: String): InamiResult<Unit>

    suspend fun importBackup(srcDocumentUri: String): InamiResult<Int>
}

@Serializable
data class LibraryBackup(
    val schemaVersion: Int = SCHEMA_VERSION,
    val exportedAtSec: Long,
    val playlists: List<BackupPlaylist> = emptyList(),
    val smartPlaylists: List<BackupSmartPlaylist> = emptyList(),
    val playStats: List<BackupPlayStat> = emptyList(),
) {
    companion object {
        const val SCHEMA_VERSION = 1
    }
}

@Serializable
data class BackupPlaylist(val name: String, val songPaths: List<String>)

@Serializable
data class BackupSmartPlaylist(val name: String, val ruleSetJson: String)

@Serializable
data class BackupPlayStat(val songPath: String, val playCount: Int, val lastPlayedSec: Long)

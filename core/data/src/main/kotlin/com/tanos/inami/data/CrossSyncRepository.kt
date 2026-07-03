package com.tanos.inami.data

import com.tanos.inami.model.CrossSyncMethod
import com.tanos.inami.model.CrossSyncStrategy
import com.tanos.inami.model.RemoteTrack

data class CrossSyncReport(
    val playlistsSynced: Int,
    val tracksMatched: Int,
    val tracksNotFound: Int,
    val playlistsFailed: Int,
    val downloadsQueued: Int = 0,
    val tracksPushed: Int = 0,
)

data class CrossSyncPlaylistLink(
    val localPlaylistId: Long,
    val remotePlaylistId: String,
    val createdAtSec: Long,
    val lastSyncedAtSec: Long? = null,
    val primary: CrossSyncPrimary = CrossSyncPrimary.YOUTUBE_MUSIC,
    val missingTrackPolicy: CrossSyncMissingTrackPolicy = CrossSyncMissingTrackPolicy.SHOW_ONLINE,
    val autoLinked: Boolean = false,
)

enum class CrossSyncPrimary { LOCAL, YOUTUBE_MUSIC }

enum class CrossSyncMissingTrackPolicy { DOWNLOAD_AND_ADD, SHOW_ONLINE }

interface CrossSyncRepository {
    /** Pulls YouTube Music playlists into their linked on-device playlists and pushes local-primary additions back. */
    suspend fun syncYouTubeMusic(
        strategy: CrossSyncStrategy = CrossSyncStrategy.ADDED_DATE,
        method: CrossSyncMethod = CrossSyncMethod.METHOD_A,
    ): Result<CrossSyncReport>
}

interface CrossSyncTrackDownloader {
    suspend fun enqueue(playlistId: Long, tracks: List<RemoteTrack>): Int
}

package com.tanos.inami.data

import com.tanos.inami.model.OnlineService
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.YouTubeMusicPlaylist
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class CrossSyncReport(
    val playlistsSynced: Int,
    /** Songs already on this phone that now stand in for an online row. */
    val tracksMatched: Int,
    val tracksNotFound: Int,
    val playlistsFailed: Int,
    val downloadsQueued: Int = 0,
    val tracksPushed: Int = 0,
    val tracksPushFailed: Int = 0,
    /** Missing songs left for the next sync because downloads can't start; [downloadsPausedReason] says why. */
    val downloadsPaused: Int = 0,
    val downloadsPausedReason: String? = null,
)

data class CrossSyncPlaylistLink(
    val localPlaylistId: Long,
    val remotePlaylistId: String,
    val createdAtSec: Long,
    val lastSyncedAtSec: Long? = null,
    val missingTrackPolicy: CrossSyncMissingTrackPolicy = CrossSyncMissingTrackPolicy.SHOW_ONLINE,
    val autoLinked: Boolean = false,
    /** A copy an auto-download switch made of an online playlist; the online entry stands in for it in lists. */
    val autoDownloadCopy: Boolean = false,
    /** The online playlist can't be edited from this account, so songs only ever come from it. */
    val followOnly: Boolean = false,
    /** The playlist came from the online account and stays that playlist for as long as it syncs, downloaded or not. */
    val fromYouTubeMusic: Boolean = false,
) {
    val service: OnlineService get() = OnlineService.ofPlaylist(remotePlaylistId)

    /** The user keeps it in sync. An opened online playlist, or a copy a download switch made, still has that choice. */
    val synced: Boolean get() = !autoLinked && !autoDownloadCopy
    val editsOnline: Boolean get() = synced && !followOnly
    val keepsOffline: Boolean get() = missingTrackPolicy == CrossSyncMissingTrackPolicy.DOWNLOAD_AND_ADD
}

enum class CrossSyncMissingTrackPolicy { DOWNLOAD_AND_ADD, SHOW_ONLINE }

data class CrossSyncDownloadRequest(
    val track: RemoteTrack,
    val position: Int,
    /** Another copy downloaded in place of [track]; its details are what the downloaded file carries. */
    val replacement: RemoteTrack? = null,
)

sealed interface CrossSyncRetry {
    data object SameCopy : CrossSyncRetry

    /** Searches for another upload of the song; [keepDetails] tags it with the failed song's title, artist and album. */
    data class AnotherCopy(val keepDetails: Boolean) : CrossSyncRetry
}

enum class PendingCrossSyncState { ACTIVE, FAILED, CANCELLED }

data class PendingPlaylistTrack(
    val playlistId: Long,
    val remoteTrack: RemoteTrack,
    val downloadId: String,
    val position: Int,
    val createdAtSec: Long,
    val state: PendingCrossSyncState = PendingCrossSyncState.ACTIVE,
    val errorReason: String? = null,
    val replacement: RemoteTrack? = null,
)

/** An online row of a playlist, and the library song that plays in its place while that song's file is there. */
data class PlaylistOnlineRow(
    val track: RemoteTrack,
    val localSongId: Long?,
    /** The row belongs to the linked online playlist; false when only this phone lists it. */
    val linked: Boolean,
)

/** One row of a playlist as it is shown: a file by its library id, or an online song by its track id. */
data class PlaylistRowId(val songId: Long? = null, val trackId: String? = null)

enum class PlaylistChangeKind { UPLOADING, UPLOAD_FAILED, NOT_FOUND_ONLINE, REMOVING, REMOVED_ONLINE }

/** A change the linked online playlist does not have yet, or a removal there that waits for the user's answer. */
data class PlaylistChange(
    val playlistId: Long,
    val key: String,
    val songId: Long?,
    val kind: PlaylistChangeKind,
    val title: String,
    val artist: String?,
    val errorReason: String? = null,
)

data class CrossSyncStatus(
    val syncing: Set<Long> = emptySet(),
    val done: Int = 0,
    val total: Int = 0,
    val failures: Map<Long, String> = emptyMap(),
    val lastReport: CrossSyncReport? = null,
    val lastError: String? = null,
) {
    val running: Boolean get() = total > 0
}

interface CrossSyncRepository {
    val status: StateFlow<CrossSyncStatus>

    /** Brings linked playlists together in both directions. Nothing is removed from a user's playlist unasked. */
    suspend fun syncYouTubeMusic(): Result<CrossSyncReport>

    suspend fun syncYouTubeMusicPlaylist(localPlaylistId: Long): Result<CrossSyncReport>

    /** Syncs one playlist, or all of them, for as long as it takes, wherever the user goes meanwhile. */
    fun syncInBackground(localPlaylistId: Long? = null)

    fun retryChanges(playlistId: Long)

    /** Answers songs that were removed online: take them out here too, or keep them on this phone only. */
    fun settleRemovedOnline(playlistId: Long, removeHere: Boolean)
}

interface CrossSyncTrackDownloader {
    suspend fun downloadBlockedReason(): String? = null

    suspend fun enqueue(playlistId: Long, requests: List<CrossSyncDownloadRequest>): Int

    suspend fun retry(pending: PendingPlaylistTrack, retry: CrossSyncRetry = CrossSyncRetry.SameCopy): Boolean

    suspend fun remove(pending: PendingPlaylistTrack)

    /** Stops all of them before the queue can start the next one. */
    suspend fun removeAll(pending: List<PendingPlaylistTrack>) = pending.forEach { remove(it) }
}

/** Turns online playlists, or single songs in them, into songs on this phone. */
interface PlaylistOfflineController {
    /** One-line results worth telling the user, wherever they are. */
    val messages: Flow<String>

    /** Playlists whose songs are being looked up before their downloads start. */
    val preparing: StateFlow<Set<Long>>

    /** Playlists whose download bar the user swiped away, by [barKey]. Null until it is known. */
    val hiddenBars: StateFlow<Set<String>?>

    /** Removes the download bar of one playlist for good; its menu still has the downloads. */
    fun hideBar(key: String)

    /**
     * Downloads every song of the playlist that is not on this phone. A linked playlist also downloads songs added
     * later; switching that off stops its downloads and keeps the finished ones.
     */
    fun setKeepOffline(playlistId: Long, enabled: Boolean)

    fun keepOffline(playlist: YouTubeMusicPlaylist)

    fun download(playlistId: Long, remoteTrackIds: Set<String>)

    /** Downloads songs of an online playlist that may have no place in the library yet. */
    fun download(playlist: YouTubeMusicPlaylist, tracks: List<RemoteTrack>)

    fun retryFailed(playlistId: Long)

    /** Keeps an online playlist in sync with itself: changes here go online and the other way round. Returns its id. */
    suspend fun keepSynced(playlist: YouTubeMusicPlaylist): Result<Long>

    /** Turns an online playlist into one of this phone that no longer follows it. Returns its id. */
    suspend fun makeLocalCopy(playlist: YouTubeMusicPlaylist): Result<Long>

    companion object {
        /** A playlist that follows an online one has the same key in both places it is shown. */
        fun barKey(playlistId: Long, remotePlaylistId: String?): String =
            remotePlaylistId?.let { "online:" + it.removePrefix("VL") } ?: "local:$playlistId"
    }
}
